package com.example.fuelprices;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

record PromotionImageData(String action, String name, byte[] bytes) {
    static final int MAX_BYTES = 512 * 1024;
    static final int MAX_SIDE = 1600;

    static PromotionImageData parse(String action, String encoded) {
        if (action == null) action = "KEEP";
        if ("KEEP".equals(action) || "REMOVE".equals(action)) {
            if (encoded != null && !encoded.isEmpty()) throw bad();
            return new PromotionImageData(action, null, null);
        }
        if (!"REPLACE".equals(action) || encoded == null || encoded.isEmpty()
                || encoded.length() > ((MAX_BYTES + 2) / 3) * 4) throw bad();
        final byte[] bytes;
        try { bytes = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException ex) { throw bad(); }
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw bad();
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw bad();
            var reader = readers.next();
            try {
                if (!"JPEG".equalsIgnoreCase(reader.getFormatName())) throw bad();
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE) throw bad();
                if (reader.read(0) == null) throw bad();
            } finally { reader.dispose(); }
        } catch (IOException | IllegalArgumentException ex) { throw bad(); }
        return new PromotionImageData(action, "uploaded-" + UUID.randomUUID() + ".jpg", bytes);
    }

    static ResponseEntity<byte[]> response(byte[] bytes) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options", "nosniff").body(bytes);
    }
    private static ResponseStatusException bad() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nederīgs akcijas attēls");
    }
}

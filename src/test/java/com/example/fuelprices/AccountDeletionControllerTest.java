package com.example.fuelprices;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import static com.example.fuelprices.AccountDeletionController.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AccountDeletionControllerTest {
    private static final String PASSWORD = "test-password-123";
    private static final String HASH = new BCryptPasswordEncoder().encode(PASSWORD);
    private JdbcTemplate jdbc;
    private AccountDeletionController controller;

    @BeforeEach void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new AccountDeletionController(jdbc);
    }
    private Jwt token(long id, String role, long version) {
        return Jwt.withTokenValue("test-token").header("alg", "HS256")
                .subject(Long.toString(id)).claim("role", role).claim("ver",version).build();
    }
    private void account(long id, String role, long version) {
        when(jdbc.queryForList(ACTIVE_SQL, id)).thenReturn(List.of(Map.of(
                "role", role, "password_hash", HASH, "token_version", version)));
        when(jdbc.update(DELETE_SQL, id)).thenReturn(1);
    }
    private void rejected(HttpStatus status, org.junit.jupiter.api.function.Executable action) {
        assertEquals(status, assertThrows(ResponseStatusException.class, action).getStatusCode());
        verify(jdbc, never()).update(eq(DELETE_SQL), anyLong());
    }
    @Test void reporterDeletesOwnAccount() {
        account(2L,"REPORTER",0L);
        controller.deleteSelf(token(2,"REPORTER",0), new SelfDelete(PASSWORD,true));
        var order = inOrder(jdbc);
        order.verify(jdbc).execute(LOCK_SQL);
        order.verify(jdbc).queryForList(ACTIVE_SQL,2L);
        order.verify(jdbc).update(DELETE_SQL,2L);
    }
    @Test void wrongPasswordRejected() {
        account(2,"REPORTER",0);
        rejected(HttpStatus.FORBIDDEN, () -> controller.deleteSelf(token(2,"REPORTER",0), new SelfDelete("wrong",true)));
    }
    @Test void confirmationRequired() {
        rejected(HttpStatus.BAD_REQUEST, () -> controller.deleteSelf(token(2,"REPORTER",0), new SelfDelete(PASSWORD,false)));
    }
    @Test void lastAdministratorCannotDeleteSelf() {
        account(1,"ADMIN",0);
        when(jdbc.queryForObject(COUNT_ADMINS_SQL,Long.class)).thenReturn(1L);
        rejected(HttpStatus.CONFLICT, () -> controller.deleteSelf(token(1,"ADMIN",0),new SelfDelete(PASSWORD,true)));
    }
    @Test void administratorCanDeleteSelfWhenAnotherRemains() {
        account(1,"ADMIN",0);
        when(jdbc.queryForObject(COUNT_ADMINS_SQL,Long.class)).thenReturn(2L);
        controller.deleteSelf(token(1,"ADMIN",0),new SelfDelete(PASSWORD,true));
        verify(jdbc).update(DELETE_SQL,1L);
    }
    @Test void adminDeletesReporter() {
        account(1,"ADMIN",0); account(2,"REPORTER",0);
        controller.deleteOther(token(1,"ADMIN",0),2,new AdminDelete(true));
        verify(jdbc).update(DELETE_SQL,2L);
    }
    @Test void adminDeletesAnotherAdministrator() {
        account(1,"ADMIN",0); account(2,"ADMIN",0);
        when(jdbc.queryForObject(COUNT_ADMINS_SQL,Long.class)).thenReturn(2L);
        controller.deleteOther(token(1,"ADMIN",0),2,new AdminDelete(true));
        verify(jdbc).update(DELETE_SQL,2L);
    }
    @Test void reporterCannotDeleteAnotherAccount() {
        account(2,"REPORTER",0);
        rejected(HttpStatus.FORBIDDEN, () -> controller.deleteOther(token(2,"REPORTER",0),1,new AdminDelete(true)));
    }
    @Test void adminCannotBypassOwnPasswordCheck() {
        account(1,"ADMIN",0);
        rejected(HttpStatus.FORBIDDEN, () -> controller.deleteOther(token(1,"ADMIN",0),1,new AdminDelete(true)));
    }
    @Test void staleTokenRejected() {
        account(2,"REPORTER",1);
        rejected(HttpStatus.UNAUTHORIZED, () -> controller.deleteSelf(token(2,"REPORTER",0),new SelfDelete(PASSWORD,true)));
    }
    @Test void deletedAccountCannotAct() {
        when(jdbc.queryForList(ACTIVE_SQL, 2L)).thenReturn(List.of());
        rejected(HttpStatus.UNAUTHORIZED, () -> controller.deleteSelf(token(2,"REPORTER",0),new SelfDelete(PASSWORD,true)));
    }
}

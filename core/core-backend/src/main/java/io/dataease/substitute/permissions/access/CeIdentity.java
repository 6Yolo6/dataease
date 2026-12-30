package io.dataease.substitute.permissions.access;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import io.dataease.auth.config.SubstituleLoginConfig;
import io.dataease.auth.vo.TokenVO;
import io.dataease.exception.DEException;
import io.dataease.exception.ErrorCategory;
import io.dataease.i18n.Translator;
import io.dataease.permission.model.V3BaseUser;
import io.dataease.permission.template.LoginTokenVerifier;
import io.dataease.permission.template.V3AuthTemplate;
import io.dataease.permission.util.V3UserUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeIdentity implements LoginTokenVerifier, V3AuthTemplate {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ISSUER = "dataease-ce";
    private final CeUserRepository users;

    public record User(String id, String account, String name, String role, boolean enabled) {
        static User of(CeUser user) {
            return new User(user.getId().toString(), user.getAccount(), user.getName(), user.getRole(), user.isEnabled());
        }

        public boolean admin() {
            return "ADMIN".equals(role);
        }
    }

    static final User ADMIN = new User("1", "admin", "管理员", "ADMIN", true);

    public User current() {
        Long id = V3UserUtil.getUid();
        if (id == null || V3UserUtil.getLink() != null || V3UserUtil.getProxy().isProxy()) throw denied();
        return active(id);
    }

    User active(Long id) {
        if (id == null) throw denied();
        if (id == 1L) return ADMIN;
        return users.findById(id).filter(CeUser::isEnabled).map(User::of).orElseThrow(CeIdentity::denied);
    }

    static DEException denied() {
        return DEException.of(ErrorCategory.FORBIDDEN, "i18n_error_forbidden");
    }

    @Override
    public V3BaseUser getUserInfo(Long uid) {
        if (uid == null) return null;
        User user = uid == 1L ? ADMIN : users.findById(uid).map(User::of).orElse(null);
        return user == null ? null : new V3BaseUser(user.account(), user.name(), 1L, null, user.enabled());
    }

    public TokenVO login(String account, String password) {
        if (StringUtils.isBlank(account) || StringUtils.isBlank(password)) throw invalidLogin();
        Long uid;
        long version;
        if (ADMIN.account().equals(account)) {
            if (!MessageDigest.isEqual(password.getBytes(StandardCharsets.UTF_8),
                    SubstituleLoginConfig.getPwd().getBytes(StandardCharsets.UTF_8))) throw invalidLogin();
            uid = 1L;
            version = 0;
        } else {
            CeUser user = users.findByAccount(account).filter(CeUser::isEnabled).orElseThrow(this::invalidLogin);
            String[] parts = user.getPasswordHash().split(":", 2);
            if (parts.length != 2 || !MessageDigest.isEqual(Base64.getDecoder().decode(parts[1]),
                    derive(password, Base64.getDecoder().decode(parts[0])))) throw invalidLogin();
            uid = user.getId();
            version = user.getTokenVersion();
        }
        return issue(uid, version);
    }

    public TokenVO refresh(String token, HttpServletRequest request) {
        Long uid = validate(token, request);
        if (uid == null || !uid.toString().equals(current().id())) throw invalidLogin();
        return issue(uid, JWT.decode(token).getClaim("ver").asLong());
    }

    private TokenVO issue(Long uid, long version) {
        Date expires = new Date(System.currentTimeMillis() + Duration.ofHours(12).toMillis());
        String token = JWT.create().withIssuer(ISSUER).withClaim("uid", uid).withClaim("ver", version)
                .withExpiresAt(expires).sign(Algorithm.HMAC256(SubstituleLoginConfig.getTokenSecret()));
        return new TokenVO(token, expires.getTime());
    }

    @Override
    public Long validate(String token, HttpServletRequest request) {
        if (StringUtils.isBlank(token)) return null;
        try {
            var jwt = JWT.require(Algorithm.HMAC256(SubstituleLoginConfig.getTokenSecret()))
                    .withIssuer(ISSUER).build().verify(token);
            Long uid = jwt.getClaim("uid").asLong();
            Long version = jwt.getClaim("ver").asLong();
            if (uid == null || version == null || jwt.getExpiresAt() == null) return null;
            if (uid == 1L) return version == 0 ? uid : null;
            return users.findById(uid).filter(CeUser::isEnabled)
                    .filter(u -> Objects.equals(version, u.getTokenVersion())).map(CeUser::getId).orElse(null);
        } catch (JWTVerificationException | IllegalArgumentException e) {
            return null;
        }
    }

    static String hash(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        var encoder = Base64.getEncoder();
        return encoder.encodeToString(salt) + ":" + encoder.encodeToString(derive(password, salt));
    }

    private static byte[] derive(String password, byte[] salt) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 600_000, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }

    private DEException invalidLogin() {
        return new DEException(ErrorCategory.UNAUTHENTICATED.code(), Translator.get("i18n_login_name_pwd_err"));
    }
}

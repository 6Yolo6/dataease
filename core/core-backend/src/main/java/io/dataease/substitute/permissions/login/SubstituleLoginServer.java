package io.dataease.substitute.permissions.login;

import io.dataease.api.permissions.login.dto.PwdLoginDTO;
import io.dataease.auth.vo.TokenVO;
import io.dataease.substitute.permissions.access.CeIdentity;
import io.dataease.utils.RsaUtils;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
@RestController
public class SubstituleLoginServer {
    private final CeIdentity identity;

    @PostMapping("/login/localLogin")
    public TokenVO localLogin(@RequestBody PwdLoginDTO dto) {
        return identity.login(RsaUtils.decryptStr(dto.getName()), RsaUtils.decryptStr(dto.getPwd()));
    }

    @GetMapping("/login/refresh")
    public TokenVO refresh(@RequestHeader("X-DE-TOKEN") String token, HttpServletRequest request) {
        return identity.refresh(token, request);
    }

    @GetMapping("/logout")
    public void logout() {
        // The client clears its login token on logout.
    }
}

package io.dataease.substitute.permissions.user;

import io.dataease.api.permissions.user.dto.LangSwitchRequest;
import io.dataease.api.permissions.user.vo.CurIpVO;
import io.dataease.api.permissions.user.vo.UserFormVO;
import io.dataease.i18n.LanguageUtils;
import io.dataease.substitute.permissions.access.CeIdentity;
import io.dataease.utils.CacheUtils;
import io.dataease.utils.IPUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Objects;

import static io.dataease.constant.CacheConstant.UserCacheConstant.USER_COMMUNITY_LANGUAGE;

@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "userServer")
@RestController
@RequestMapping("/user")
public class SubstituteUserServer {
    private final CeIdentity identity;

    @GetMapping("/info")
    public Map<String, Object> info() {
        var user = identity.current();
        String language = Objects.toString(CacheUtils.get(USER_COMMUNITY_LANGUAGE, languageKey(user)), "zh-CN");
        return Map.of("id", user.id(), "account", user.account(), "name", user.name(), "role", user.role(),
                "oid", "1", "language", language);
    }

    @GetMapping("/personInfo")
    public UserFormVO personInfo() {
        var user = identity.current();
        UserFormVO form = new UserFormVO();
        form.setId(Long.valueOf(user.id()));
        form.setAccount(user.account());
        form.setName(user.name());
        form.setIp(IPUtils.get());
        form.setModel("lose");
        return form;
    }

    @GetMapping("/ipInfo")
    public CurIpVO ipInfo() {
        var user = identity.current();
        CurIpVO ip = new CurIpVO();
        ip.setAccount(user.account());
        ip.setName(user.name());
        ip.setIp(IPUtils.get());
        return ip;
    }

    @PostMapping("/switchLanguage")
    public void switchLanguage(@Valid @RequestBody LangSwitchRequest request) {
        String lang = LanguageUtils.requireSupported(request == null ? null : request.getLang());
        CacheUtils.put(USER_COMMUNITY_LANGUAGE, languageKey(identity.current()), lang);
    }

    private String languageKey(CeIdentity.User user) {
        return "1".equals(user.id()) ? "de" : "de-" + user.id();
    }
}

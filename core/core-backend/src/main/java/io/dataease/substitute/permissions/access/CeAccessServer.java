package io.dataease.substitute.permissions.access;

import io.dataease.substitute.permissions.access.CeAccessManage.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/ce")
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeAccessServer {
    private final CeAccessManage access;

    @GetMapping("/users")
    public List<CeIdentity.User> users() {
        return access.users();
    }

    @PostMapping("/users")
    public CeIdentity.User saveUser(@Valid @RequestBody UserEdit edit) {
        return access.saveUser(edit);
    }

    @GetMapping("/grants")
    public List<Grant> grants() {
        return access.grants();
    }

    @PostMapping("/grants")
    public void saveGrant(@Valid @RequestBody Grant edit) {
        access.saveGrant(edit);
    }

    @GetMapping("/audit")
    public List<Audit> audit() {
        return access.events();
    }

    @GetMapping("/boards")
    public List<Resource> boards() {
        return access.resources(true);
    }

    @GetMapping("/resources")
    public List<Resource> resources() {
        return access.resources(false);
    }
}

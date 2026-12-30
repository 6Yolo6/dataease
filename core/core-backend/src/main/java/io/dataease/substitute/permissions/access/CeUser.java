package io.dataease.substitute.permissions.access;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Comment;

@Getter
@Setter
@Entity
@Table(name = "ce_user")
@Comment("社区版本地账号，内置管理员仍读取实例配置")
public class CeUser {
    @Id
    private Long id;
    @Column(nullable = false, unique = true, length = 64)
    private String account;
    @Column(nullable = false, length = 128)
    private String name;
    @Column(name = "role_code", nullable = false, length = 16)
    private String role;
    @Column(nullable = false)
    private boolean enabled;
    @Column(name = "password_hash", nullable = false, length = 128)
    private String passwordHash;
    @Comment("停用、重置或变更角色后使历史登录失效")
    @Column(name = "token_version", nullable = false)
    private long tokenVersion;
}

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
@Table(name = "ce_access_audit")
@Comment("社区版账号、授权、发布和导出记录")
public class CeAudit {
    @Id
    private Long id;
    @Column(name = "operator_name", nullable = false, length = 64)
    private String operator;
    @Column(name = "event_type", nullable = false, length = 48)
    private String action;
    @Column(nullable = false, length = 512)
    private String detail;
    @Column(name = "event_time", nullable = false)
    private Long time;
}

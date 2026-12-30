package io.dataease.substitute.permissions.access;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Comment;

@Getter
@Setter
@Entity
@Table(name = "ce_resource_grant", uniqueConstraints = @UniqueConstraint(columnNames = {
        "subject_type", "subject_id", "resource_type", "resource_id"}))
@Comment("社区版用户和固定角色的资源授权")
public class CeGrant {
    @Id
    private Long id;
    @Column(name = "subject_type", nullable = false, length = 8)
    private String subjectType;
    @Column(name = "subject_id", nullable = false, length = 24)
    private String subjectId;
    @Column(name = "resource_type", nullable = false, length = 16)
    private String resourceType;
    @Column(name = "resource_id", nullable = false)
    private Long resourceId;
    @Comment("逗号分隔的 VIEW、EDIT、PUBLISH、DELETE、EXPORT")
    @Column(nullable = false, length = 64)
    private String actions;
}

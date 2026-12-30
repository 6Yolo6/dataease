package io.dataease.substitute.permissions.access;

import io.dataease.initSql.Version;
import io.dataease.listener.sql.CoreSqlBlock;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeSchema implements CoreSqlBlock {
    private final JdbcTemplate jdbc;

    @Override
    public Version getVersion() {
        return new Version("2.45");
    }

    @Override
    public void execute() {
        jdbc.execute("""
                create table if not exists ce_user (
                    id bigint primary key, account varchar(64) not null unique, name varchar(128) not null,
                    role_code varchar(16) not null, enabled boolean not null,
                    password_hash varchar(128) not null, token_version bigint not null
                )""");
        jdbc.execute("""
                create table if not exists ce_resource_grant (
                    id bigint primary key, subject_type varchar(8) not null, subject_id varchar(24) not null,
                    resource_type varchar(16) not null, resource_id bigint not null, actions varchar(64) not null,
                    unique(subject_type, subject_id, resource_type, resource_id)
                )""");
        jdbc.execute("""
                create table if not exists ce_access_audit (
                    id bigint primary key, operator_name varchar(64) not null, event_type varchar(48) not null,
                    detail varchar(512) not null, event_time bigint not null
                )""");
    }
}

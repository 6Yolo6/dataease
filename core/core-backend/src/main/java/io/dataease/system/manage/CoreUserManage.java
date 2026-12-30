package io.dataease.system.manage;

import io.dataease.license.config.XpackInteract;
import io.dataease.permission.template.V3AuthTemplate;
import io.dataease.utils.CommonBeanFactory;
import org.springframework.stereotype.Component;

@Component
public class CoreUserManage {


    @XpackInteract(value = "coreUserManage", replace = true)
    public String getUserName(Long uid) {
        V3AuthTemplate users = CommonBeanFactory.getBean(V3AuthTemplate.class);
        if (users == null) return "管理员";
        var user = users.getUserInfo(uid);
        return user == null ? null : user.getName();
    }
}

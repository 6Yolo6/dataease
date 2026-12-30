package io.dataease.substitute.permissions.access;

import io.dataease.permission.util.V3UserUtil;
import io.dataease.resource.CommunityAccess.Action;
import io.dataease.utils.LocalModelUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static io.dataease.substitute.permissions.access.CeAccessManage.id;
import static io.dataease.substitute.permissions.access.CeIdentity.denied;

/** Match the resolved MVC method so aliases, servlet prefixes and HTTP encodings use the same policy. */
@Component
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeEndpointPolicy implements WebMvcConfigurer, HandlerInterceptor {
    private final CeIdentity identity;
    private final CeAccessManage access;
    private final CeQuerySecurity queries;

    // Public bootstrap and share entry points retain their existing SDK authentication.
    private static final Set<String> PUBLIC = Set.of(
            "SubstituleLoginServer.localLogin", "RestIndexController.dekey", "RestIndexController.model",
            "RestIndexController.xpackModel", "LicenseServer.version", "LicenseServer.validate",
            "SysParameterServer.ui", "SysParameterServer.defaultLogin", "SysParameterServer.i18nOptions",
            "SysParameterServer.RequestTimeOut", "SysParameterServer.defaultSettings", "SysParameterServer.shareBase",
            "FontServer.list", "FontServer.defaultFont", "FontServer.download", "MapServer.getWorldTree",
            "XpackShareServer.proxyInfo", "XpackShareServer.validatePwd", "ExportCenterServer.download");

    // Each resource-bearing request below has an additional page, field or chart check in the server/advice.
    private static final Set<String> COMMON = Set.of(
            "SubstituleLoginServer.refresh", "SubstituleLoginServer.logout", "SubstituteUserServer.info", "SubstituteUserServer.personInfo",
            "SubstituteUserServer.switchLanguage", "SubstituteUserServer.ipInfo", "SubstituleOrgServer.mounted",
            "MenuServer.query", "MsgCenterServer.count", "CeAccessServer.boards", "CeAccessServer.resources",
            "SysParameterServer.queryOnlineMap", "SysParameterServer.queryOnlineMapByMapType",
            "SysParameterServer.queryBasicSetting",
            "CustomGeoServer.listCustomGeoArea", "CustomGeoServer.getCustomGeoArea",
            "CustomGeoServer.getCustomGeoSubAreaOptions", "VisualizationWatermarkService.getWatermarkInfo",
            "VisualizationSubjectService.query", "VisualizationSubjectService.querySubjectWithGroup",
            "VisualizationBackgroundService.findAll", "DataVisualizationServer.tree", "DataVisualizationServer.findById",
            "DataVisualizationServer.findResourceName", "DataVisualizationServer.exportLogPDF",
            "DataVisualizationServer.exportLogImg", "ChartDataServer.getData", "ChartDataServer.innerExportDetails",
            "DatasetDataServer.getFieldEnum", "DatasetDataServer.getFieldEnumObj", "DatasetDataServer.getFieldValueTree",
            "DatasetFieldServer.multFieldValues", "DatasetFieldServer.multFieldValuesForPermissions",
            "ExportCenterServer.exportTasks", "ExportCenterServer.exportLimit", "ExportCenterServer.pager",
            "ExportCenterServer.delete", "ExportCenterServer.deleteAll", "ExportCenterServer.generateDownloadUri");

    private static final Set<String> DESIGN = Set.of(
            "DataVisualizationServer.saveCanvas", "DataVisualizationServer.updateCanvas", "DataVisualizationServer.nameCheck",
            "DataVisualizationServer.checkCanvasChange", "DataVisualizationServer.updatePublishStatus",
            "DataVisualizationServer.recoverToPublished", "DataVisualizationServer.deleteLogic",
            "DatasetTreeServer.tree", "DatasetTreeServer.panelGetDsDetails", "DatasetTreeServer.getSqlParams",
            "DatasetTreeServer.detailWithPerm", "DatasetFieldServer.listByDsIds", "DatasetFieldServer.getFunction",
            "DatasetFieldServer.save", "ChartDataServer.validateCalcField", "ChartDataServer.getFieldData",
            "ChartDataServer.getDrillFieldData", "StaticResourceServer.upload");

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method) || LocalModelUtils.isDesktop()) return true;
        Class<?> type = ClassUtils.getUserClass(method.getBeanType());
        if (!type.getName().startsWith("io.dataease.") || type.getSimpleName().equals("IndexController")) return true;
        String operation = type.getSimpleName() + "." + method.getMethod().getName();
        if (V3UserUtil.getLink() != null || PUBLIC.contains(operation)) return true;
        var user = identity.current();
        if (user.admin() || COMMON.contains(operation)) return true;
        boolean developer = "DEVELOPER".equals(user.role());
        if (developer && DESIGN.contains(operation)) return true;
        @SuppressWarnings("unchecked")
        var path = (Map<String, String>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        switch (operation) {
            case "DataVisualizationServer.findDvType", "VisualizationStoreServer.favorited",
                 "VisualizationOuterParamsService.getOuterParamsInfo" -> {
                Long page = id(path.getOrDefault("dvId", path.get("id")));
                access.requirePage(page, developer && access.can(page, Action.EDIT) ? Action.EDIT : Action.VIEW);
            }
            case "VisualizationLinkageService.getVisualizationAllLinkageInfo",
                 "VisualizationLinkJumpService.queryVisualizationJumpInfo" ->
                    access.requirePage(id(path.get("dvId")), "core".equals(path.get("resourceTable")) ? Action.VIEW : Action.EDIT);
            case "VisualizationOuterParamsService.queryWithVisualizationId", "DataVisualizationServer.updateCheckVersion" ->
                    access.requirePage(id(path.get("dvId")), Action.EDIT);
            case "DatasetTreeServer.get", "DatasetTreeServer.details", "DatasetFieldServer.listByDatasetGroup",
                 "DatasetFieldServer.listByDQ", "DatasetFieldServer.listFieldsWithPermissions" -> access.dataset(id(path.get("id")));
            case "ChartViewServer.listByDQ" -> {
                Long dataset = id(path.get("id"));
                access.dataset(dataset);
                if (!Objects.equals(path.get("chartId"), "0")) queries.checkChartEdit(id(path.get("chartId")), dataset);
            }
            case "ResourceApi.checkPermission" -> {
                String kind = path.get("type");
                Long resource = id(path.get("id"));
                if ("dataset".equals(kind)) access.dataset(resource);
                else if ("dashboard".equals(kind) || "dataV".equals(kind)) {
                    access.requirePage(resource, developer && access.can(resource, Action.EDIT) ? Action.EDIT : Action.VIEW);
                } else throw denied();
            }
            default -> throw denied();
        }
        return true;
    }
}

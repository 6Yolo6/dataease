package io.dataease.substitute.permissions.access;

import io.dataease.api.chart.request.ChartCalcFieldValidateRequest;
import io.dataease.api.chart.request.ChartExcelRequest;
import io.dataease.api.dataset.dto.DataSetExportRequest;
import io.dataease.api.dataset.dto.EnumValueRequest;
import io.dataease.api.dataset.dto.MultFieldValuesRequest;
import io.dataease.api.visualization.request.DataVisualizationBaseRequest;
import io.dataease.extensions.datasource.dto.DatasetTableFieldDTO;
import io.dataease.extensions.view.dto.ChartViewDTO;
import io.dataease.permission.util.V3UserUtil;
import io.dataease.resource.CommunityAccess.Action;
import io.dataease.utils.LocalModelUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Set;

import static io.dataease.substitute.permissions.access.CeIdentity.denied;

/** Check the already-deserialized request, including nested IDs, before provider calls and cache reads. */
@ControllerAdvice
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeRequestAdvice extends RequestBodyAdviceAdapter {
    private final CeAccessManage access;
    private final CeIdentity identity;
    private final CeQuerySecurity queries;

    @Override
    public boolean supports(MethodParameter parameter, Type targetType, Class<? extends HttpMessageConverter<?>> converter) {
        String owner = ClassUtils.getUserClass(parameter.getContainingClass()).getSimpleName();
        return Set.of("ChartDataServer", "DatasetDataServer", "DatasetTreeServer", "DatasetFieldServer",
                "DataVisualizationServer", "ChartDataApi", "DatasetDataApi", "DatasetTreeApi", "DatasetTableApi",
                "DataVisualizationApi").contains(owner);
    }

    @Override
    public Object afterBodyRead(Object body, HttpInputMessage input, MethodParameter parameter, Type type,
                                Class<? extends HttpMessageConverter<?>> converter) {
        if (LocalModelUtils.isDesktop() || V3UserUtil.getLink() != null) return body;
        boolean admin = identity.current().admin();
        String method = parameter.getMethod().getName();
        if (body instanceof DataVisualizationBaseRequest page) {
            if (method.startsWith("exportLog")) {
                if (!admin) access.requirePage(page.getId(), Action.EXPORT);
                access.audit("EXPORT", method + " " + page.getId());
            } else if (!admin && "checkCanvasChange".equals(method)) {
                access.requirePage(page.getId(), Action.EDIT);
            }
        } else if (body instanceof ChartExcelRequest export) {
            if (!admin) queries.prepareExport(export);
            access.audit("EXPORT", "page=" + export.getDvId() + " chart=" + export.getViewId());
        } else if (body instanceof DataSetExportRequest dataset) {
            if (!admin) throw denied();
            access.audit("EXPORT", "dataset=" + dataset.getId());
        } else if (!admin) {
            if (body instanceof ChartViewDTO chart) return queries.query(chart, method);
            if (body instanceof EnumValueRequest filter) queries.options(filter);
            if (body instanceof MultFieldValuesRequest filter) queries.options(filter);
            if (body instanceof DatasetTableFieldDTO field) queries.checkFieldEdit(field);
            if (body instanceof ChartCalcFieldValidateRequest field) {
                access.dataset(field.getDatasetId());
                queries.checkChartEdit(field.getChartId(), field.getDatasetId());
            }
            if (body instanceof List<?> ids) {
                for (Object entry : ids) {
                    if (!(entry instanceof Long id)) throw denied();
                    access.dataset(id);
                }
            }
        }
        return body;
    }
}

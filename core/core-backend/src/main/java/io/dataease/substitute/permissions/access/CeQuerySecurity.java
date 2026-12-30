package io.dataease.substitute.permissions.access;

import io.dataease.api.chart.request.ChartExcelRequest;
import io.dataease.api.dataset.dto.EnumValueRequest;
import io.dataease.api.dataset.dto.MultFieldValuesRequest;
import io.dataease.chart.dao.auto.mapper.CoreChartViewRepository;
import io.dataease.chart.manage.ChartViewManege;
import io.dataease.dao.auto.entity.CoreDatasetTableField;
import io.dataease.dao.auto.repo.CoreDatasetTableFieldRepository;
import io.dataease.dataset.utils.DatasetUtils;
import io.dataease.extensions.datasource.dto.DatasetTableFieldDTO;
import io.dataease.extensions.view.dto.ChartExtFilterDTO;
import io.dataease.extensions.view.dto.ChartExtRequest;
import io.dataease.extensions.view.dto.ChartViewDTO;
import io.dataease.permission.util.V3UserUtil;
import io.dataease.resource.CommunityAccess.Action;
import io.dataease.utils.ServletUtils;
import io.dataease.visualization.dao.auto.mapper.SnapshotCoreChartViewRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Stream;

import static io.dataease.substitute.permissions.access.CeAccessManage.id;
import static io.dataease.substitute.permissions.access.CeIdentity.denied;

@Service
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeQuerySecurity {
    private final CeAccessManage access;
    private final CeIdentity identity;
    private final ObjectProvider<ChartViewManege> chartViews;
    private final CoreDatasetTableFieldRepository fields;
    private final SnapshotCoreChartViewRepository drafts;
    private final CoreChartViewRepository charts;

    private Long board() {
        String header = ServletUtils.getHead("X-CE-Board");
        return header == null || header.isBlank() ? null : id(header);
    }

    void checkChartEdit(Long chart, Long dataset) {
        if (chart == null || chart <= 0) throw denied();
        // The editor assigns new chart IDs before the first save.
        var draft = drafts.findById(chart);
        if (draft.isPresent()) {
            access.requirePage(draft.get().getSceneId(), Action.EDIT);
            if (dataset == null) access.dataset(draft.get().getTableId());
        } else {
            charts.findById(chart).ifPresent(c -> {
                access.requirePage(c.getSceneId(), Action.EDIT);
                if (dataset == null) access.dataset(c.getTableId());
            });
        }
    }

    void checkFieldEdit(DatasetTableFieldDTO field) {
        if (field.getId() == null || field.getChartId() == null || !Objects.equals(field.getExtField(), 2)) throw denied();
        checkChartEdit(field.getChartId(), field.getDatasetGroupId());
        if (field.getDatasetGroupId() != null) access.dataset(field.getDatasetGroupId());
        if (drafts.findById(field.getChartId()).isEmpty() && charts.findById(field.getChartId()).isEmpty()
                && field.getDatasetGroupId() == null) throw denied();
        fields.findById(field.getId()).ifPresent(existing -> {
            if (!field.getChartId().equals(existing.getChartId())) throw denied();
        });
    }

    ChartViewDTO query(ChartViewDTO request, String method) {
        Long page = request.getSceneId();
        Long board = board();
        if (page == null) page = board;
        if (board != null && !board.equals(page)) throw denied();
        if ("DEVELOPER".equals(identity.current().role()) && (page == null || page <= 0 || access.can(page, Action.EDIT))) {
            if (page != null && page > 0) access.requirePage(page, Action.EDIT);
            access.dataset(request.getTableId());
            checkChartEdit(request.getId(), request.getTableId());
            if (Boolean.TRUE.equals(request.getIsExcelExport()) || Boolean.TRUE.equals(request.getExportDatasetOriginData())) {
                throw denied();
            }
            return request;
        }
        if (!"getData".equals(method) || page == null || request.getId() == null) throw denied();
        ChartViewDTO trusted = published(request, page);
        DatasetUtils.viewEncode(trusted);
        return trusted;
    }

    void prepareExport(ChartExcelRequest request) {
        Long page = id(request.getDvId());
        access.requirePage(page, Action.EXPORT);
        var view = request.getViewInfo();
        if (view == null || !Objects.equals(id(request.getViewId()), view.getId())
                || "dataset".equalsIgnoreCase(request.getDownloadType())) throw denied();
        request.setViewInfo(published(view, page));
    }

    private ChartViewDTO published(ChartViewDTO request, Long page) {
        access.requirePage(page, Action.VIEW);
        if (request.getSceneId() != null && !page.equals(request.getSceneId())) throw denied();
        CeBindings bindings = new CeBindings(access.page(page).getComponentData());
        if (!bindings.contains(request.getId())) throw denied();
        var chart = chartViews.getObject().getDetails(request.getId(), "core");
        if (chart == null || !page.equals(chart.getSceneId()) || chart.getTableId() == null
                || !chart.getTableId().equals(request.getTableId()) || Boolean.TRUE.equals(request.getIsExcelExport())
                || Boolean.TRUE.equals(request.getExportDatasetOriginData())) throw denied();
        // Retain only interactive values. Dimensions, formulas, custom filters and SQL come from the published chart.
        ChartExtRequest runtime = request.getChartExtRequest();
        if (runtime == null) runtime = new ChartExtRequest();
        var filters = bindings.chartFilters(chart.getId());
        checkFilters(runtime.getFilter(), filters);
        Set<Long> allowed = new HashSet<>(filters);
        Stream.of(chart.getXAxis(), chart.getXAxisExt(), chart.getYAxis(), chart.getYAxisExt(), chart.getDrillFields(),
                        chart.getExtStack(), chart.getExtLabel(), chart.getExtTooltip(), chart.getExtColor())
                .filter(Objects::nonNull).flatMap(Collection::stream).forEach(field -> allowed.add(field.getId()));
        checkFilters(runtime.getLinkageFilters(), allowed);
        checkFilters(runtime.getOuterParamsFilters(), allowed);
        checkFilters(runtime.getWebParamsFilters(), allowed);
        runtime.setExcelExportFlag(false);
        runtime.setResultMode(chart.getResultMode());
        runtime.setResultCount(chart.getResultCount());
        runtime.setUser(V3UserUtil.getUid());
        chart.setChartExtRequest(runtime);
        return chart;
    }

    private static void checkFilters(List<ChartExtFilterDTO> filters, Set<Long> allowed) {
        if (filters == null) return;
        for (var filter : filters) {
            if (filter == null || filter.getFieldId() == null || filter.getCustomFilter() != null
                    || filter.getParameters() != null && !filter.getParameters().isEmpty()) throw denied();
            for (String field : filter.getFieldId().split(",", -1)) {
                if (!allowed.contains(id(field))) throw denied();
            }
            filter.setDatasetTableField(null);
            filter.setDatasetTableFieldList(null);
        }
    }

    void options(MultFieldValuesRequest request) {
        if (request.getFieldIds() == null || request.getFieldIds().isEmpty()) throw denied();
        request.setUserId(V3UserUtil.getUid());
        Set<Long> ids = new HashSet<>(request.getFieldIds());
        if (request.getSort() != null && request.getSort().getId() != null) ids.add(request.getSort().getId());
        options(ids, null);
    }

    void options(EnumValueRequest request) {
        if (request.getQueryId() == null) throw denied();
        Set<Long> ids = new HashSet<>();
        ids.add(request.getQueryId());
        if (request.getDisplayId() != null) ids.add(request.getDisplayId());
        if (request.getSortId() != null) ids.add(request.getSortId());
        options(ids, request.getFilter());
    }

    private void options(Set<Long> ids, List<ChartExtFilterDTO> filters) {
        Long page = board();
        if ("DEVELOPER".equals(identity.current().role()) && (page == null || access.can(page, Action.EDIT))) {
            if (page != null) access.requirePage(page, Action.EDIT);
            if (filters != null) {
                for (var filter : filters) {
                    if (filter.getFieldId() == null) throw denied();
                    for (String value : filter.getFieldId().split(",")) ids.add(id(value));
                }
            }
            for (CoreDatasetTableField field : load(ids)) access.dataset(field.getDatasetGroupId());
            return;
        }
        if (page == null) throw denied();
        access.requirePage(page, Action.VIEW);
        Set<Long> allowed = new CeBindings(access.page(page).getComponentData()).optionFields();
        if (!allowed.containsAll(ids)) throw denied();
        checkFilters(filters, allowed);
        load(ids);
    }

    private List<CoreDatasetTableField> load(Set<Long> ids) {
        if (ids.contains(null)) throw denied();
        List<CoreDatasetTableField> result = fields.findAllById(ids);
        if (result.size() != ids.size()) throw denied();
        return result;
    }
}

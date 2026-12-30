package io.dataease.chart.charts.impl.mix;

import io.dataease.extensions.view.dto.*;
import io.dataease.api.chart.dto.Series;
import org.junit.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MixHandlerTest {
    @Test
    public void drillStackKeepsYearAndAggregatesRightAxisByYear() {
        var handler = new StackMixHandler();
        var years = fields(List.of("year"));
        var path = fields(List.of("category", "branch", "sub_branch"));
        var view = new ChartViewDTO();
        view.setXAxis(years);
        view.setExtStack(fields(List.of("category")));
        view.setDrillFields(path);
        view.setYAxis(fields(List.of("score")));
        view.setYAxisExt(fields(List.of("yoy")));
        view.setExtBubble(new ArrayList<>());
        view.setExtLabel(new ArrayList<>());
        view.setExtTooltip(new ArrayList<>());
        for (int depth = 1; depth <= 2; depth++) {
            var format = handler.formatAxis(view);
            var axes = format.getAxisMap();
            var drillAxis = new ArrayList<>(path.subList(1, depth + 1));
            drillAxis.forEach(field -> field.setSource(FieldSource.DRILL));
            format.getContext().put("drillAxis", drillAxis);
            axes.get(ChartAxis.xAxis).addAll(drillAxis);
            var filters = new ArrayList<ChartExtFilterDTO>();
            for (int i = 0; i < depth; i++) {
                var parent = new ChartExtFilterDTO();
                parent.setFilterType(1);
                parent.setFieldId(path.get(i).getId().toString());
                filters.add(parent);
            }
            CustomFilterResult result = handler.customFilter(view, filters, format);
            assertEquals(depth, result.getFilterList().size());
            assertEquals(List.of(years.getFirst().getId(), path.get(depth).getId()),
                    axes.get(ChartAxis.xAxis).stream().map(ChartViewFieldDTO::getId).toList());
            assertEquals(List.of(), format.getContext().get("drillAxis"));
            var left = handler.buildNormalResult(view, format, result,
                    Collections.singletonList(new String[]{"2024", "技术改造", "123.45"}));
            var bar = (AxisChartDataAntVDTO) ((List<Series>) left.get("data")).getFirst().getData().getFirst();
            assertEquals("2024", bar.getName());
            assertEquals("技术改造", bar.getCategory());
            assertEquals(new BigDecimal("123.45"), bar.getValue());
            axes.remove(ChartAxis.extStack);
            axes.put(ChartAxis.xAxis, years);
            axes.put(ChartAxis.yAxis, view.getYAxisExt());
            format.getContext().put("isRight", "isRight");
            var right = handler.buildNormalResult(view, format, result,
                    Collections.singletonList(new String[]{"2024", null}));
            var line = (AxisChartDataAntVDTO) ((List<Series>) right.get("data")).getFirst().getData().getFirst();
            assertEquals("2024", line.getName());
            assertEquals("yoy", line.getCategory());
            assertNull(line.getValue());
        }
    }

    @Test
    public void rightLegendRemainsSubcategoryAfterDrilling() {
        verify(List.of("month"), List.of("region"), List.of("day"),
                new String[]{"2026-09", "华东", "2026-09-01", "12"}, "2026-09-01", "华东");
    }

    @Test
    public void rightLegendRemainsSubcategoryAcrossMultipleDrillLevels() {
        verify(List.of("area"), List.of("status"), List.of("province", "city"),
                new String[]{"华东", "新品", "浙江", "杭州", "12"}, "杭州", "新品");
    }

    @Test
    public void rightLegendWorksBeforeDrillingOrAfterReturningToRoot() {
        verify(List.of("area"), List.of("status"), List.of(),
                new String[]{"华东", "新品", "12"}, "华东", "新品");
    }

    @Test
    public void multipleBaseAndSubcategoryFieldsKeepTheirPositions() {
        verify(List.of("area", "month"), List.of("status", "region"), List.of("day"),
                new String[]{"华东", "2026-09", "新品", "上海", "2026-09-01", "12"},
                "2026-09-01", "新品\n上海");
    }

    @Test
    public void missingSubcategoryUsesMetricName() {
        verify(List.of("area"), List.of(), List.of("province"),
                new String[]{"华东", "浙江", "12"}, "浙江", "销售额");
    }

    private void verify(List<String> baseNames, List<String> categoryNames, List<String> drillNames,
                        String[] row, String expectedName, String expectedCategory) {
        List<ChartViewFieldDTO> base = fields(baseNames);
        List<ChartViewFieldDTO> categories = fields(categoryNames);
        List<ChartViewFieldDTO> axes = new ArrayList<>(base);
        axes.addAll(categories);
        axes.addAll(fields(drillNames));
        Map<ChartAxis, List<ChartViewFieldDTO>> axisMap = new HashMap<>();
        axisMap.put(ChartAxis.xAxis, axes);
        axisMap.put(ChartAxis.xAxisExt, categories);
        axisMap.put(ChartAxis.yAxis, fields(List.of("销售额")));
        Map<String, Object> context = new HashMap<>();
        context.put("xAxisBase", base);
        context.put("isRight", "isRight");
        AxisFormatResult format = new AxisFormatResult(axisMap, context);
        ChartViewDTO view = new ChartViewDTO();
        view.setExtLabel(Collections.emptyList());
        view.setExtTooltip(Collections.emptyList());
        List<ChartExtFilterDTO> filters = new ArrayList<>();
        if (!drillNames.isEmpty()) {
            ChartExtFilterDTO drill = new ChartExtFilterDTO();
            drill.setFilterType(1);
            filters.add(drill);
        }
        CustomFilterResult filter = new CustomFilterResult(filters, new HashMap<>());
        for (MixHandler handler : List.of(new MixHandler(), new GroupMixHandler(), new StackMixHandler())) {
            Map<String, Object> result = handler.buildNormalResult(view, format, filter, Collections.singletonList(row));
            List<Series> series = (List<Series>) result.get("data");
            AxisChartDataAntVDTO point = (AxisChartDataAntVDTO) series.get(0).getData().get(0);
            assertEquals(expectedName, point.getName());
            assertEquals(expectedCategory, point.getCategory());
            assertEquals(new BigDecimal("12"), point.getValue());
            assertEquals(axes.size(), point.getDimensionList().size());
        }
    }

    private List<ChartViewFieldDTO> fields(List<String> names) {
        List<ChartViewFieldDTO> fields = new ArrayList<>();
        for (String name : names) {
            ChartViewFieldDTO field = new ChartViewFieldDTO();
            field.setId((long) name.hashCode());
            field.setName(name);
            fields.add(field);
        }
        return fields;
    }
}

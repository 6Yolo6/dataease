package io.dataease.chart.charts.impl.mix;

import io.dataease.chart.utils.ChartDataBuild;
import io.dataease.extensions.view.dto.*;
import lombok.Getter;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
public class StackMixHandler extends MixHandler {
    @Getter
    private final String type = "chart-mix-stack";

    @Override
    public AxisFormatResult formatAxis(ChartViewDTO view) {
        var axisMap = new HashMap<ChartAxis, List<ChartViewFieldDTO>>();
        var context = new HashMap<String, Object>();
        AxisFormatResult result = new AxisFormatResult(axisMap, context);
        //左轴分组子维度,非分组不需要
        axisMap.put(ChartAxis.xAxisExt, Collections.emptyList());
        //左轴堆叠子维度,非堆叠不需要
        axisMap.put(ChartAxis.extStack, view.getExtStack());
        //左轴指标
        axisMap.put(ChartAxis.yAxis, view.getYAxis());
        //右轴分组子维度
        axisMap.put(ChartAxis.extBubble, view.getExtBubble());
        //右轴指标
        axisMap.put(ChartAxis.yAxisExt, view.getYAxisExt());
        //去除除了x轴以外的排序
        axisMap.forEach((k, v) -> {
            if (!ChartAxis.extStack.equals(k)) {
                v.forEach(x -> x.setSort("none"));
            }
        });
        axisMap.put(ChartAxis.extLabel, view.getExtLabel());
        axisMap.put(ChartAxis.extTooltip, view.getExtTooltip());
        //图表整体主维度
        var xAxis = new ArrayList<>(view.getXAxis());
        var xAxisStack = new ArrayList<>(view.getXAxis());
        xAxisStack.addAll(view.getExtStack());
        axisMap.put(ChartAxis.xAxis, xAxisStack);
        context.put("xAxisBase", xAxis);
        axisMap.put(ChartAxis.drill, new ArrayList<>(view.getDrillFields()));
        return result;
    }

    @Override
    public <T extends CustomFilterResult> T customFilter(ChartViewDTO view, List<ChartExtFilterDTO> filterList, AxisFormatResult formatResult) {
        T result = super.customFilter(view, filterList, formatResult);
        var axes = formatResult.getAxisMap();
        var stack = axes.get(ChartAxis.extStack);
        var drill = axes.get(ChartAxis.drill);
        var drillAxis = (List<ChartViewFieldDTO>) formatResult.getContext().get("drillAxis");
        if (CollectionUtils.isEmpty(stack) || CollectionUtils.isEmpty(drillAxis) || CollectionUtils.isEmpty(drill)
                || !Objects.equals(stack.getFirst().getId(), drill.getFirst().getId())) {
            return result;
        }

        // 通用钻取已生成路径过滤条件。堆叠项钻取只切换左轴分组，右轴按原横轴汇总整条路径。
        var next = drillAxis.getLast();
        var xAxis = axes.get(ChartAxis.xAxis);
        if (xAxis.stream().noneMatch(field -> Objects.equals(field.getId(), next.getId()))
                || drill.stream().noneMatch(field -> Objects.equals(field.getId(), next.getId()))) {
            return result;
        }
        xAxis.removeIf(field -> field.getSource() == FieldSource.DRILL || Objects.equals(field.getId(), stack.getFirst().getId()));
        formatResult.getContext().put("xAxisBase", new ArrayList<>(xAxis));
        xAxis.add(next);
        axes.put(ChartAxis.extStack, new ArrayList<>(List.of(next)));
        formatResult.getContext().put("drillAxis", new ArrayList<ChartViewFieldDTO>());
        formatResult.getContext().put("stackDrill", true);
        return result;
    }

    @Override
    public Map<String, Object> buildNormalResult(ChartViewDTO view, AxisFormatResult formatResult, CustomFilterResult filterResult, List<String[]> data) {
        var axes = formatResult.getAxisMap();
        var extStack = axes.get(ChartAxis.extStack);
        var yAxis = axes.get(ChartAxis.yAxis);
        var xAxis = axes.get(ChartAxis.xAxis);
        if (Boolean.TRUE.equals(formatResult.getContext().get("stackDrill"))) {
            var base = (List<ChartViewFieldDTO>) formatResult.getContext().get("xAxisBase");
            if (CollectionUtils.isEmpty(extStack)) {
                return ChartDataBuild.transMixChartDataAntV(base, xAxis, axes.get(ChartAxis.xAxisExt), yAxis, view, data, false, true, false);
            }
            return ChartDataBuild.transMixChartStackDataAntV(base, xAxis, extStack, yAxis, view, data, false);
        }
        if (CollectionUtils.isEmpty(extStack)) {
            return super.buildNormalResult(view, formatResult, filterResult, data);
        }
        boolean isDrill = filterResult.getFilterList().stream().anyMatch(ele -> ele.getFilterType() == 1);
        var drillAxis = xAxis.stream().filter(axis -> FieldSource.DRILL == axis.getSource()).toList();
        var xAxisBase = xAxis.subList(0, xAxis.size() - extStack.size() - drillAxis.size());
        return ChartDataBuild.transMixChartStackDataAntV(xAxisBase, xAxis, extStack, yAxis, view, data, isDrill);
    }
}

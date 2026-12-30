package io.dataease.substitute.permissions.access;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.dataease.exception.DEException;
import io.dataease.exception.ErrorCategory;

import java.util.*;

/** Only actual chart components and query bindings count. A stale chart database row is insufficient. */
final class CeBindings {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Set<Long> charts = new HashSet<>();
    private final Set<Long> options = new HashSet<>();
    private final Map<Long, Set<Long>> filters = new HashMap<>();

    CeBindings(String document) {
        if (document == null || document.isBlank()) return;
        try {
            List<JsonNode> conditions = new ArrayList<>();
            collect(MAPPER.readTree(document), conditions);
            conditions.forEach(this::condition);
        } catch (JsonProcessingException e) {
            throw DEException.of(ErrorCategory.VALIDATION, "i18n_error_invalid_parameter");
        }
    }

    boolean contains(Long chart) {
        return charts.contains(chart);
    }

    Set<Long> optionFields() {
        return options;
    }

    Set<Long> chartFilters(Long chart) {
        return filters.getOrDefault(chart, Set.of());
    }

    Set<Long> fieldIds() {
        Set<Long> result = new HashSet<>(options);
        filters.values().forEach(result::addAll);
        return result;
    }

    private void collect(JsonNode components, List<JsonNode> conditions) {
        if (!components.isArray()) return;
        for (JsonNode component : components) {
            JsonNode children = component.path("propValue");
            switch (component.path("component").asText()) {
                case "UserView" -> charts.add(component.path("id").asLong());
                case "VQuery" -> children.forEach(conditions::add);
                case "DeTabs" -> children.forEach(tab -> collect(tab.path("componentData"), conditions));
                case "Group", "VGroup" -> collect(children, conditions);
            }
        }
    }

    private void condition(JsonNode item) {
        add(options, item.path("field").path("id"));
        add(options, item.path("displayId"));
        add(options, item.path("sortId"));
        // The native selector unions one mapped field per selected chart, even across datasets.
        if (item.path("optionValueSource").asInt() == 0) {
            JsonNode mappings = item.path("checkedFieldsMap");
            for (JsonNode selected : item.path("checkedFields")) {
                if (charts.contains(selected.asLong())) add(options, mappings.path(selected.asText()));
            }
        }
        item.path("treeFieldList").forEach(field -> add(options, field.isObject() ? field.path("id") : field));
        item.path("treeCheckedList").forEach(this::condition);
        for (String key : List.of("checkedFieldsMap", "checkedFieldsMapArr", "checkedFieldsMapArrNum")) {
            item.path(key).fields().forEachRemaining(entry -> {
                if (!entry.getKey().matches("[0-9]+")) return;
                var ids = filters.computeIfAbsent(CeAccessManage.id(entry.getKey()), ignored -> new HashSet<>());
                if (entry.getValue().isArray()) entry.getValue().forEach(field -> add(ids, field));
                else add(ids, entry.getValue());
            });
        }
    }

    private static void add(Set<Long> ids, JsonNode field) {
        if (field.asLong() > 0) ids.add(field.asLong());
    }
}

package io.dataease.substitute.permissions.access;

import io.dataease.api.chart.request.ChartExcelRequest;
import io.dataease.api.visualization.request.DataVisualizationBaseRequest;
import io.dataease.chart.dao.auto.mapper.CoreChartViewRepository;
import io.dataease.constant.BusiResourceEnum;
import io.dataease.dao.auto.entity.CoreDatasetTableField;
import io.dataease.dao.auto.entity.CoreExportTask;
import io.dataease.dao.auto.entity.DataVisualizationInfo;
import io.dataease.dao.auto.repo.CoreDatasetTableFieldRepository;
import io.dataease.dao.auto.repo.PerBusiResourceRepository;
import io.dataease.dataset.dao.auto.mapper.CoreDatasetGroupRepository;
import io.dataease.exception.DEException;
import io.dataease.exception.ErrorCategory;
import io.dataease.model.BusiNodeVO;
import io.dataease.resource.CommunityAccess;
import io.dataease.substitute.permissions.access.CeIdentity.User;
import io.dataease.utils.IDUtils;
import io.dataease.utils.JsonUtil;
import io.dataease.utils.RsaUtils;
import io.dataease.visualization.dao.auto.mapper.DataVisualizationInfoRepository;
import io.dataease.visualization.dao.auto.mapper.SnapshotCoreChartViewRepository;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Stream;

import static io.dataease.substitute.permissions.access.CeIdentity.denied;

@Service
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "loginServer")
public class CeAccessManage implements CommunityAccess {
    private final CeIdentity identity;
    private final CeUserRepository users;
    private final CeGrantRepository grants;
    private final CeAuditRepository audit;
    private final DataVisualizationInfoRepository pages;
    private final CoreDatasetGroupRepository datasets;
    private final PerBusiResourceRepository registrations;
    private final SnapshotCoreChartViewRepository drafts;
    private final CoreChartViewRepository charts;
    private final CoreDatasetTableFieldRepository fields;

    public record UserEdit(Long id, @NotNull @Pattern(regexp = "[A-Za-z0-9_.-]{1,64}") String account,
                           @NotBlank @Size(max = 128) String name,
                           @NotNull @Pattern(regexp = "ADMIN|DEVELOPER|VIEWER") String role,
                           @NotNull Boolean enabled, String pwd) {}
    public record Grant(@NotNull @Pattern(regexp = "USER|ROLE") String subjectType,
                        @NotBlank @Size(max = 24) String subjectId,
                        @NotNull @Pattern(regexp = "PAGE|DATASET") String resourceType,
                        @NotNull @Pattern(regexp = "[1-9][0-9]{0,18}") String resourceId,
                        @NotNull Set<@NotNull Action> actions) {}
    public record Resource(String id, String name, String type, Integer status, Set<Action> actions) {}
    public record Audit(String id, String operator, String action, String detail, Long time) {}

    private void admin() {
        if (!identity.current().admin()) throw denied();
    }

    public List<User> users() {
        admin();
        return Stream.concat(Stream.of(CeIdentity.ADMIN), users.findAll().stream().map(User::of)).toList();
    }

    @Transactional
    public User saveUser(UserEdit edit) {
        admin();
        boolean creating = edit.id() == null;
        if ("admin".equalsIgnoreCase(edit.account()) || identity.current().id().equals(String.valueOf(edit.id()))) {
            throw denied();
        }
        CeUser user;
        if (creating) {
            if (users.findByAccount(edit.account()).isPresent()) {
                throw DEException.of(ErrorCategory.CONFLICT, "i18n_error_conflict");
            }
            user = new CeUser();
            user.setAccount(edit.account());
            user.setId(IDUtils.snowID());
        } else {
            user = users.findForUpdateById(edit.id()).orElseThrow(CeIdentity::denied);
            if (!user.getAccount().equals(edit.account())) throw invalid();
        }
        boolean reset = StringUtils.isNotBlank(edit.pwd());
        if (creating && !reset) throw invalid();
        if (reset) {
            String pwd = RsaUtils.decryptStr(edit.pwd());
            if (StringUtils.isBlank(pwd) || pwd.length() < 8 || pwd.length() > 72) throw invalid();
            user.setPasswordHash(CeIdentity.hash(pwd));
        }
        if (reset || user.isEnabled() != edit.enabled() || !edit.role().equals(user.getRole())) {
            user.setTokenVersion(user.getTokenVersion() + 1);
        }
        user.setName(edit.name().trim());
        user.setRole(edit.role());
        user.setEnabled(edit.enabled());
        users.saveAndFlush(user);
        String event = creating ? "CREATE_USER" : reset ? "RESET_PASSWORD" : "UPDATE_USER";
        audit(event, edit.account() + " role=" + edit.role() + " enabled=" + edit.enabled());
        return User.of(user);
    }

    public List<Grant> grants() {
        admin();
        return grants.findAll().stream().map(g -> new Grant(g.getSubjectType(), g.getSubjectId(),
                g.getResourceType(), g.getResourceId().toString(), actions(g))).toList();
    }

    @Transactional
    public void saveGrant(Grant edit) {
        admin();
        if ("USER".equals(edit.subjectType())) {
            if (!users.existsById(id(edit.subjectId()))) throw invalid();
        } else if (!Set.of("DEVELOPER", "VIEWER").contains(edit.subjectId())) throw invalid();
        Long resourceId = id(edit.resourceId());
        if (!edit.actions().isEmpty()) {
            if ("DATASET".equals(edit.resourceType())) {
                if (!Set.of(Action.VIEW).equals(edit.actions())) throw invalid();
                dataset(resourceId);
            } else {
                page(resourceId);
            }
        }
        replaceGrant(edit, resourceId);
    }

    private void replaceGrant(Grant edit, Long id) {
        var existing = grants.findBySubjectTypeAndSubjectIdAndResourceTypeAndResourceId(
                edit.subjectType(), edit.subjectId(), edit.resourceType(), id);
        if (edit.actions().isEmpty()) {
            existing.ifPresent(grants::delete);
        } else {
            CeGrant grant = existing.orElseGet(CeGrant::new);
            if (grant.getId() == null) grant.setId(IDUtils.snowID());
            grant.setSubjectType(edit.subjectType());
            grant.setSubjectId(edit.subjectId());
            grant.setResourceType(edit.resourceType());
            grant.setResourceId(id);
            grant.setActions(String.join(",", edit.actions().stream().sorted().map(Enum::name).toList()));
            grants.save(grant);
        }
        audit(edit.actions().isEmpty() ? "REVOKE" : "GRANT", edit.subjectType() + " " + edit.subjectId()
                + " " + edit.resourceType() + " " + id + " " + edit.actions());
    }

    @Override
    public void audit(String action, String detail) {
        CeAudit entry = new CeAudit();
        entry.setId(IDUtils.snowID());
        entry.setOperator(identity.current().account());
        entry.setTime(System.currentTimeMillis());
        entry.setAction(action);
        entry.setDetail(detail);
        audit.save(entry);
    }

    public List<Audit> events() {
        admin();
        return audit.findFirst200ByOrderByTimeDescIdDesc().stream()
                .map(e -> new Audit(e.getId().toString(), e.getOperator(), e.getAction(), e.getDetail(), e.getTime()))
                .toList();
    }

    private EnumSet<Action> actions(CeGrant grant) {
        EnumSet<Action> result = EnumSet.noneOf(Action.class);
        for (String code : grant.getActions().split(",")) result.add(Action.valueOf(code));
        return result;
    }

    private Map<Long, Set<Action>> effective(User user, boolean dataset) {
        Map<Long, Set<Action>> rights = new HashMap<>();
        if (user.admin() || dataset && "VIEWER".equals(user.role())) return rights;
        String kind = dataset ? "DATASET" : "PAGE";
        for (CeGrant grant : grants.findEffective(user.id(), user.role())) {
            if (!kind.equals(grant.getResourceType())) continue;
            var allowed = actions(grant);
            if ("VIEWER".equals(user.role())) allowed.retainAll(Set.of(Action.VIEW, Action.EXPORT));
            rights.computeIfAbsent(grant.getResourceId(), key -> EnumSet.noneOf(Action.class)).addAll(allowed);
        }
        return rights;
    }

    private boolean published(Integer status) {
        return Objects.equals(status, 1) || Objects.equals(status, 2);
    }

    public List<Resource> resources(boolean publishedOnly) {
        var user = identity.current();
        var rights = effective(user, false);
        List<Resource> result = new ArrayList<>();
        for (var row : grants.pages()) {
            var actions = user.admin() ? EnumSet.allOf(Action.class) : rights.getOrDefault(row.getId(), Set.of());
            boolean visible = actions.contains(Action.VIEW) && published(row.getStatus());
            if (!visible && (publishedOnly || actions.isEmpty() || "VIEWER".equals(user.role()))) continue;
            result.add(new Resource(row.getId().toString(), row.getName(), row.getType(), row.getStatus(), actions));
        }
        if (!publishedOnly && !"VIEWER".equals(user.role())) {
            var allowed = effective(user, true);
            for (var row : grants.datasets()) {
                if (user.admin() || allowed.containsKey(row.getId())) {
                    result.add(new Resource(row.getId().toString(), row.getName(), "dataset", 1, Set.of(Action.VIEW)));
                }
            }
        }
        return result;
    }

    DataVisualizationInfo page(Long id) {
        if (id == null || id <= 0 || registrations.existsById(id)) throw denied();
        return pages.findById(id).filter(p -> "leaf".equals(p.getNodeType()) && p.getPid() != null && p.getPid() >= 0
                && ("dashboard".equals(p.getType()) || "dataV".equals(p.getType()))
                && !Boolean.TRUE.equals(p.getDeleteFlag())).orElseThrow(CeIdentity::denied);
    }

    boolean can(Long id, Action action) {
        var user = identity.current();
        return user.admin() || effective(user, false).getOrDefault(id, Set.of()).contains(action);
    }

    @Override
    public void requirePage(Long id, Action action) {
        var page = page(id);
        if (!can(id, action)) throw denied();
        if ((action == Action.VIEW || action == Action.EXPORT) && !published(page.getStatus())) throw denied();
        if (action == Action.EXPORT && !can(id, Action.VIEW)) throw denied();
    }

    @Override
    public void requireDownload(CoreExportTask task) {
        User owner = identity.active(task.getUserId());
        if (owner.admin()) return;
        if (!"chart".equals(task.getExportFromType()) || task.getExportFrom() == null) throw denied();
        ChartExcelRequest export = JsonUtil.parseObject(task.getParams(), ChartExcelRequest.class);
        if (export == null || !task.getExportFrom().equals(id(export.getViewId()))) throw denied();
        Long board = id(export.getDvId());
        var permissions = effective(owner, false).getOrDefault(board, Set.of());
        if (!permissions.containsAll(Set.of(Action.VIEW, Action.EXPORT))) throw denied();
        var saved = page(board);
        if (!published(saved.getStatus()) || !new CeBindings(saved.getComponentData()).contains(task.getExportFrom())) {
            throw denied();
        }
        var chart = charts.findById(task.getExportFrom()).orElseThrow(CeIdentity::denied);
        if (!board.equals(chart.getSceneId()) || export.getViewInfo() == null
                || !Objects.equals(chart.getTableId(), export.getViewInfo().getTableId())) throw denied();
    }

    void dataset(Long id) {
        if (id == null || registrations.existsById(id) || datasets.findById(id)
                .filter(d -> "dataset".equals(d.getNodeType())).isEmpty()) throw denied();
        var user = identity.current();
        if (!user.admin() && !effective(user, true).containsKey(id)) throw denied();
    }

    @Override
    public void checkCreate(Long pid, BusiResourceEnum type) {
        var user = identity.current();
        if (user.admin()) return;
        if (!"DEVELOPER".equals(user.role()) || type != BusiResourceEnum.PANEL && type != BusiResourceEnum.SCREEN
                || pid != null && pid != 0L) throw denied();
    }

    @Override
    public void checkCanvas(DataVisualizationBaseRequest request, boolean create) {
        if (identity.current().admin()) return;
        if (create) {
            if (request.getId() != null && pages.existsById(request.getId()) || "copy".equals(request.getOptType())
                    || request.getNodeType() != null && !"leaf".equals(request.getNodeType())) throw denied();
            request.setId(null);
        } else {
            requirePage(request.getId(), Action.EDIT);
            var saved = page(request.getId());
            if (!Objects.equals(saved.getPid(), request.getPid())) throw denied();
            request.setOrgId(saved.getOrgId());
            request.setType(saved.getType());
            request.setCreateBy(saved.getCreateBy());
            request.setNodeType(saved.getNodeType());
            request.setDeleteFlag(false);
        }
        if (request.getAppData() != null || request.getTemplateId() != null || request.getMaterialBundle() != null
                || Boolean.TRUE.equals(request.getOrgRoot())) throw denied();
        var bindings = new CeBindings(request.getComponentData());
        var fieldIds = bindings.fieldIds();
        if (!fieldIds.isEmpty()) {
            var savedFields = fields.findAllById(fieldIds);
            if (savedFields.size() != fieldIds.size()) throw denied();
            savedFields.stream().map(CoreDatasetTableField::getDatasetGroupId).distinct().forEach(this::dataset);
        }
        if (request.getCanvasViewInfo() == null) return;
        var ids = request.getCanvasViewInfo().keySet();
        if (!ids.isEmpty()) {
            if (charts.findAllById(ids).stream().anyMatch(c -> !Objects.equals(request.getId(), c.getSceneId()))
                    || drafts.findAllById(ids).stream().anyMatch(c -> !Objects.equals(request.getId(), c.getSceneId()))) {
                throw denied();
            }
        }
        request.getCanvasViewInfo().forEach((key, view) -> {
            if (view == null || !key.equals(view.getId())) throw denied();
            if (view.getTableId() != null) dataset(view.getTableId());
        });
    }

    @Override
    public void created(Long id) {
        var user = identity.current();
        if (!user.admin()) replaceGrant(new Grant("USER", user.id(), "PAGE", id.toString(),
                EnumSet.of(Action.VIEW, Action.EDIT)), id);
    }

    @Override
    public void checkDelete(Long id, boolean rootOrgNode) {
        if (identity.current().admin()) return;
        if (rootOrgNode) throw denied();
        requirePage(id, Action.DELETE);
    }

    @Override
    public void deleted(Set<Long> ids) {
        if (ids.isEmpty()) return;
        grants.deleteByResourceTypeAndResourceIdIn("PAGE", ids);
        for (Long id : ids) audit("DELETE", id.toString());
    }

    @Override
    public int weight(Long id) {
        if (identity.current().admin()) return 9;
        if (can(id, Action.EDIT)) return 7;
        return can(id, Action.EXPORT) ? 5 : 1;
    }

    @Override
    public List<BusiNodeVO> filterTree(List<BusiNodeVO> nodes, boolean dataset) {
        var user = identity.current();
        if (user.admin()) return nodes;
        Map<Long, Set<Action>> allowed = new HashMap<>();
        for (var resource : resources(false)) {
            if (dataset == "dataset".equals(resource.type())) allowed.put(id(resource.id()), resource.actions());
        }
        return retain(nodes, allowed, "DEVELOPER".equals(user.role()) && !dataset);
    }

    private List<BusiNodeVO> retain(List<BusiNodeVO> nodes, Map<Long, Set<Action>> allowed, boolean create) {
        if (nodes == null) return List.of();
        List<BusiNodeVO> result = new ArrayList<>();
        for (var node : nodes) {
            var actions = allowed.getOrDefault(node.getId(), Set.of());
            boolean root = Objects.equals(node.getId(), 0L);
            if (Boolean.TRUE.equals(node.getLeaf())) {
                if (actions.isEmpty()) continue;
            } else {
                node.setChildren(retain(node.getChildren(), allowed, create));
                if (!root && node.getChildren().isEmpty()) continue;
            }
            node.setWeight(root && create || actions.contains(Action.EDIT) ? 7 : actions.contains(Action.EXPORT) ? 5 : 1);
            result.add(node);
        }
        return result;
    }

    static Long id(String value) {
        try {
            long id = Long.parseLong(value);
            if (id <= 0 || !Long.toString(id).equals(value)) throw invalid();
            return id;
        } catch (NumberFormatException e) {
            throw invalid();
        }
    }

    private static DEException invalid() {
        return DEException.of(ErrorCategory.VALIDATION, "i18n_error_invalid_parameter");
    }
}

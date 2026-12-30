package io.dataease.substitute.permissions.access;

import io.dataease.api.font.dto.FontDto;
import io.dataease.api.visualization.request.DataVisualizationBaseRequest;
import io.dataease.auth.config.SubstituleLoginConfig;
import io.dataease.chart.dao.auto.mapper.CoreChartViewRepository;
import io.dataease.chart.manage.ChartViewManege;
import io.dataease.dao.auto.entity.CoreDatasetTableField;
import io.dataease.dao.auto.entity.DataVisualizationInfo;
import io.dataease.dao.auto.repo.CoreDatasetTableFieldRepository;
import io.dataease.dao.auto.repo.PerBusiResourceRepository;
import io.dataease.dataset.dao.auto.mapper.CoreDatasetGroupRepository;
import io.dataease.exception.DEException;
import io.dataease.extensions.view.dto.ChartExtFilterDTO;
import io.dataease.extensions.view.dto.ChartExtRequest;
import io.dataease.extensions.view.dto.ChartViewDTO;
import io.dataease.font.server.FontServer;
import io.dataease.i18n.Translator;
import io.dataease.map.server.MapServer;
import io.dataease.permission.util.V3UserUtil;
import io.dataease.resource.CommunityAccess.Action;
import io.dataease.utils.LocalModelUtils;
import io.dataease.visualization.dao.auto.mapper.DataVisualizationInfoRepository;
import io.dataease.visualization.dao.auto.mapper.SnapshotCoreChartViewRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.method.HandlerMethod;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CeAccessTest {
    private static final String DOCUMENT = """
            [{"component":"UserView","id":"20"},
             {"component":"VQuery","propValue":[{"field":{"id":"41"},"displayId":"42",
             "checkedFieldsMap":{"20":"43"}}]}]""";
    private final CeUserRepository users = mock(CeUserRepository.class);
    private final CeGrantRepository grants = mock(CeGrantRepository.class);
    private final DataVisualizationInfoRepository pages = mock(DataVisualizationInfoRepository.class);
    private final CoreDatasetTableFieldRepository fields = mock(CoreDatasetTableFieldRepository.class);
    private final DataVisualizationInfo page = new DataVisualizationInfo();
    private final CeIdentity identity = new CeIdentity(users);
    private final CeUser user = new CeUser();
    private final CeAccessManage access = new CeAccessManage(identity, users, grants, mock(CeAuditRepository.class),
            pages, mock(CoreDatasetGroupRepository.class), mock(PerBusiResourceRepository.class),
            mock(SnapshotCoreChartViewRepository.class), mock(CoreChartViewRepository.class), fields);
    private MessageSource previousMessages;

    @BeforeEach
    void prepare() {
        previousMessages = (MessageSource) ReflectionTestUtils.getField(Translator.class, "messageSource");
        new Translator().setMessageSource(new StaticMessageSource());
        V3UserUtil.clear();
        V3UserUtil.setUid(11L);
        user.setId(11L);
        user.setAccount("person");
        user.setEnabled(true);
        user.setRole("VIEWER");
        when(users.findById(11L)).thenReturn(Optional.of(user));
        page.setId(10L);
        page.setPid(0L);
        page.setNodeType("leaf");
        page.setType("dashboard");
        page.setStatus(1);
        page.setComponentData(DOCUMENT);
        when(pages.findById(10L)).thenReturn(Optional.of(page));
        when(grants.findEffective("11", "VIEWER")).thenReturn(List.of(grant("VIEW")));
    }

    @AfterEach
    void clear() {
        V3UserUtil.clear();
        new Translator().setMessageSource(previousMessages);
    }

    private static CeGrant grant(String actions) {
        var grant = new CeGrant();
        grant.setResourceType("PAGE");
        grant.setResourceId(10L);
        grant.setActions(actions);
        return grant;
    }

    @Test
    void anonymousBootstrapAllowsFontAndMapReadsButProtectsAdministration() throws NoSuchMethodException {
        V3UserUtil.clear();
        var policy = new CeEndpointPolicy(identity, access, mock(CeQuerySecurity.class));
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var font = new FontServer();
        try (var model = mockStatic(LocalModelUtils.class)) {
            model.when(LocalModelUtils::isDesktop).thenReturn(false);
            for (var handler : List.of(new HandlerMethod(font, "list", FontDto.class),
                    new HandlerMethod(font, "defaultFont"),
                    new HandlerMethod(font, "download", String.class, HttpServletResponse.class),
                    new HandlerMethod(new MapServer(), "getWorldTree"))) {
                assertTrue(policy.preHandle(request, response, handler), handler.toString());
            }
            var changeFont = new HandlerMethod(font, "changeDefault", FontDto.class);
            var listUsers = new HandlerMethod(new CeAccessServer(access), "users");
            assertThrows(DEException.class, () -> policy.preHandle(request, response, changeFont));
            assertThrows(DEException.class, () -> policy.preHandle(request, response, listUsers));
            V3UserUtil.setUid(11L);
            assertThrows(DEException.class, () -> policy.preHandle(request, response, listUsers));
            V3UserUtil.setUid(1L);
            assertTrue(policy.preHandle(request, response, listUsers));
        }
    }

    @Test
    void roleAndUserGrantsRespectViewerCeilingAndPublishedState() {
        when(grants.findEffective("11", "VIEWER")).thenReturn(List.of(grant("VIEW"), grant("EDIT,PUBLISH,EXPORT")));
        access.requirePage(10L, Action.EXPORT);
        assertThrows(DEException.class, () -> access.requirePage(10L, Action.EDIT));
        assertThrows(DEException.class, () -> access.requirePage(10L, Action.PUBLISH));
        page.setStatus(2);
        access.requirePage(10L, Action.VIEW);
        page.setStatus(0);
        assertThrows(DEException.class, () -> access.requirePage(10L, Action.VIEW));
        assertThrows(DEException.class, () -> access.requirePage(10L, Action.EXPORT));
        page.setStatus(1);
        when(grants.findEffective("11", "VIEWER")).thenReturn(List.of());
        assertThrows(DEException.class, () -> access.requirePage(10L, Action.VIEW));
    }

    @Test
    void tokenInvalidatedByDisableAndVersionChange() {
        try (var config = mockStatic(SubstituleLoginConfig.class)) {
            config.when(SubstituleLoginConfig::getTokenSecret).thenReturn(UUID.randomUUID().toString());
            String password = UUID.randomUUID().toString();
            user.setPasswordHash(CeIdentity.hash(password));
            user.setTokenVersion(3L);
            when(users.findByAccount("person")).thenReturn(Optional.of(user));
            var login = identity.login("person", password);
            String token = identity.refresh(login.getToken(), null).getToken();
            assertEquals(11L, identity.validate(token, null));
            user.setEnabled(false);
            assertNull(identity.validate(token, null));
            assertThrows(DEException.class, identity::current);
            user.setEnabled(true);
            user.setTokenVersion(4L);
            assertNull(identity.validate(token, null));
            assertThrows(DEException.class, () -> identity.refresh(token, null));
        }
    }

    @Test
    void mergedOptionsOnlyIncludeCheckedChartsStillOnTheCanvas() {
        var bindings = new CeBindings("""
                [{"component":"VQuery","propValue":[
                  {"optionValueSource":0,"checkedFields":["20","21","22"],
                   "checkedFieldsMap":{"20":"41","21":"42","22":"43","23":"44"}},
                  {"optionValueSource":0,"checkedFields":["20"],
                   "checkedFieldsMap":{"20":"41","21":"45"}}]},
                 {"component":"UserView","id":"20"},
                 {"component":"UserView","id":"21"}]""");
        assertEquals(Set.of(41L, 42L), bindings.optionFields());
    }

    @Test
    void onlyBoundPublishedChartAndFiltersAreUsed() {
        var views = mock(ChartViewManege.class);
        var beans = new StaticListableBeanFactory();
        beans.addBean("views", views);
        var queries = new CeQuerySecurity(access, identity, beans.getBeanProvider(ChartViewManege.class), fields,
                mock(SnapshotCoreChartViewRepository.class), mock(CoreChartViewRepository.class));
        var saved = chart();
        saved.setType("bar");
        when(views.getDetails(20L, "core")).thenReturn(saved);
        var query = chart();
        query.setType("table-info");
        var runtime = new ChartExtRequest();
        var filter = new ChartExtFilterDTO();
        filter.setFieldId("43");
        runtime.setFilter(List.of(filter));
        runtime.setUser(1L);
        query.setChartExtRequest(runtime);
        var result = queries.query(query, "getData");
        assertEquals("bar", result.getType());
        assertEquals(11L, result.getChartExtRequest().getUser());
        filter.setFieldId("47");
        assertThrows(DEException.class, () -> queries.query(query, "getData"));
        query.setTableId(31L);
        query.setChartExtRequest(null);
        assertThrows(DEException.class, () -> queries.query(query, "getData"));
        query.setId(21L);
        assertThrows(DEException.class, () -> queries.query(query, "getData"));
        verify(views, never()).getDetails(21L, "core");
    }

    private static ChartViewDTO chart() {
        var view = new ChartViewDTO();
        view.setId(20L);
        view.setSceneId(10L);
        view.setTableId(30L);
        return view;
    }

    @Test
    void filterDatasetsMustAlsoBeGrantedToDeveloper() {
        user.setRole("DEVELOPER");
        var request = new DataVisualizationBaseRequest();
        request.setComponentData(DOCUMENT);
        var unauthorized = new CoreDatasetTableField();
        unauthorized.setDatasetGroupId(39L);
        var ids = Set.of(41L, 42L, 43L);
        when(fields.findAllById(ids)).thenReturn(List.of(unauthorized, unauthorized, unauthorized));
        assertThrows(DEException.class, () -> access.checkCanvas(request, true));
        verify(fields).findAllById(ids);
    }
}

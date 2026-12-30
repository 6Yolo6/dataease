package io.dataease.resource;

import io.dataease.api.visualization.request.DataVisualizationBaseRequest;
import io.dataease.constant.BusiResourceEnum;
import io.dataease.dao.auto.entity.CoreExportTask;
import io.dataease.model.BusiNodeVO;

import java.util.List;
import java.util.Set;

/** Optional policy supplied by the standalone CE login provider. */
public interface CommunityAccess {
    enum Action { VIEW, EDIT, PUBLISH, DELETE, EXPORT }

    void requirePage(Long id, Action action);
    void checkCreate(Long pid, BusiResourceEnum type);
    void checkCanvas(DataVisualizationBaseRequest request, boolean create);
    void created(Long id);
    void checkDelete(Long id, boolean rootOrgNode);
    void deleted(Set<Long> ids);
    void requireDownload(CoreExportTask task);
    void audit(String action, String detail);
    int weight(Long id);
    List<BusiNodeVO> filterTree(List<BusiNodeVO> nodes, boolean datasets);
}

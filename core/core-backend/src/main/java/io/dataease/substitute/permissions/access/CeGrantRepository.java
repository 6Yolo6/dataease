package io.dataease.substitute.permissions.access;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface CeGrantRepository extends JpaRepository<CeGrant, Long> {
    Optional<CeGrant> findBySubjectTypeAndSubjectIdAndResourceTypeAndResourceId(
            String subjectType, String subjectId, String resourceType, Long resourceId);

    void deleteByResourceTypeAndResourceIdIn(String resourceType, Set<Long> ids);

    interface ResourceRow {
        Long getId();
        String getName();
        String getType();
        Integer getStatus();
    }

    @Query("""
            select v.id as id, v.name as name, v.type as type, v.status as status
              from DataVisualizationInfo v
             where v.nodeType='leaf' and v.type in ('dashboard','dataV') and v.pid >= 0
               and (v.deleteFlag=false or v.deleteFlag is null)
               and not exists (select r.id from PerBusiResource r where r.id=v.id)
             order by v.updateTime desc, v.id desc""")
    List<ResourceRow> pages();

    @Query("""
            select d.id as id, d.name as name, 'dataset' as type, 1 as status
              from CoreDatasetGroup d where d.nodeType='dataset'
               and not exists (select r.id from PerBusiResource r where r.id=d.id)
             order by d.name, d.id""")
    List<ResourceRow> datasets();

    @Query("select g from CeGrant g where (g.subjectType='USER' and g.subjectId=?1) " +
            "or (g.subjectType='ROLE' and g.subjectId=?2)")
    List<CeGrant> findEffective(String userId, String role);
}

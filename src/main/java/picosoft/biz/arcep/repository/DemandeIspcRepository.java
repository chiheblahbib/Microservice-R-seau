package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.ispc.DemandeIspc;

import java.util.List;

/** Depot de DemandeIspc. */
@Repository
public interface DemandeIspcRepository extends JpaRepository<DemandeIspc, Long>,
        JpaSpecificationExecutor<DemandeIspc> {

    /** Les AUTRES dossiers que `exclu` qui portent un code ISPC attribue. */
    @Query("select d from DemandeIspc d "
         + "where d.codeIspcAttribue is not null and trim(d.codeIspcAttribue) <> '' and d.id <> :exclu")
    List<DemandeIspc> findAttribuesHors(@Param("exclu") Long exclu);
}

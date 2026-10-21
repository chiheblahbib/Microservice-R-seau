package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.pq.BlocNumeros;

import java.util.List;

/** Depot de BlocNumeros. */
@Repository
public interface BlocNumerosRepository extends JpaRepository<BlocNumeros, Long>,
        JpaSpecificationExecutor<BlocNumeros> {

    /**
     * L'ancien bloc attribue ligne a ligne, sur les AUTRES dossiers que `exclu` (dossiers
     * anterieurs au tableau des blocs a attribuer), avec leur dossier (join fetch).
     */
    @Query("select b from BlocNumeros b join fetch b.demandePq d "
         + "where b.blocAttribue is not null and trim(b.blocAttribue) <> '' and d.id <> :exclu")
    List<BlocNumeros> findAttribuesHors(@Param("exclu") Long exclu);
}

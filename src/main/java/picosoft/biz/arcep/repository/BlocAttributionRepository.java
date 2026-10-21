package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.pq.BlocAttribution;

import java.util.List;

/** Depot de BlocAttribution. */
@Repository
public interface BlocAttributionRepository extends JpaRepository<BlocAttribution, Long> {

    /**
     * Les blocs a attribuer saisis sur les AUTRES dossiers que `exclu`, avec leur dossier
     * (join fetch) pour en donner la reference sans une requete par ligne.
     */
    @Query("select a from BlocAttribution a join fetch a.demandePq d "
         + "where a.bloc is not null and trim(a.bloc) <> '' and d.id <> :exclu")
    List<BlocAttribution> findHors(@Param("exclu") Long exclu);
}

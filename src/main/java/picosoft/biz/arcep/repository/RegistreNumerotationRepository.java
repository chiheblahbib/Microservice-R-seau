package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.shared.RegistreNumerotation;
import picosoft.biz.arcep.domain.shared.enumeration.TypeRessourceNumerotation;

import java.util.Collection;
import java.util.List;

/** Depot du registre des ressources de numerotation attribuees. */
@Repository
public interface RegistreNumerotationRepository extends JpaRepository<RegistreNumerotation, Long> {

    /** Le dossier a-t-il deja inscrit ses ressources ? L'inscription ne se fait qu'une fois. */
    boolean existsByTypeRessourceAndDemandeId(TypeRessourceNumerotation typeRessource, Long demandeId);

    /**
     * Les lignes de ces types qui ne viennent pas du dossier `exclu` de `typeExclu`, quel
     * que soit leur statut -- l'appelant trie --, et celles qui ne viennent d'aucun dossier.
     */
    @Query("select r from RegistreNumerotation r where r.typeRessource in :types "
         + "and (r.demandeId is null or r.typeRessource <> :typeExclu or r.demandeId <> :exclu)")
    List<RegistreNumerotation> findHors(@Param("types") Collection<TypeRessourceNumerotation> types,
                                        @Param("typeExclu") TypeRessourceNumerotation typeExclu,
                                        @Param("exclu") Long exclu);
}

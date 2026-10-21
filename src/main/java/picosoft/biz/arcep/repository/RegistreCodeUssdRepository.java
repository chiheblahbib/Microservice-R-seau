package picosoft.biz.arcep.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import picosoft.biz.arcep.domain.ussd.RegistreCodeUssd;

import java.util.List;

/** Depot du registre des codes USSD attribues. */
@Repository
public interface RegistreCodeUssdRepository extends JpaRepository<RegistreCodeUssd, Long> {

    /** Le dossier a-t-il deja inscrit ses codes ? L'inscription ne se fait qu'une fois. */
    boolean existsByDemandeId(Long demandeId);

    /**
     * Les lignes du registre venues d'un AUTRE dossier que `exclu`, quel que soit leur
     * statut -- l'appelant trie --, et celles qui ne viennent d'aucun dossier.
     */
    @Query("select r from RegistreCodeUssd r where r.demandeId is null or r.demandeId <> :exclu")
    List<RegistreCodeUssd> findHors(@Param("exclu") Long exclu);
}

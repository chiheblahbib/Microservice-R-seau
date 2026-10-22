package picosoft.biz.arcep.service.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Une ligne de la fiche de facturation et de l'ordre de recette DRRRS.
 *
 * Les modeles Jasper (FicheFacturation<Type>, OrdreRecetteDrrrs) lisent
 * `lignesFacturation[]` dans `data` quand le dossier en porte, et retombent
 * sinon sur une ligne unique de frais de dossier. Un type dont l'annexe
 * tarifaire compte plusieurs postes -- l'implantation : frais d'etude de dossier
 * et redevance d'implantation -- pose donc ses lignes ici, sans toucher au
 * modele commun de l'ordre de recette.
 *
 * Serialisable : le DTO de sortie qui la porte est range, serialise en Java,
 * dans la variable Flowable `data`.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LigneFacturationDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String designation;

    /** Code comptable (code nature) du poste, lu dans le referentiel ; null s'il n'y est pas. */
    private String codeNature;

    private BigDecimal quantite;

    private BigDecimal prixUnitaire;

    private BigDecimal montant;
}

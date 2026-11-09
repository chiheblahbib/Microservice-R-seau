package picosoft.biz.arcep.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.PropertyAccessorFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Les champs d'un dossier DRRRS que le demandeur en ligne ne lit pas, ou n'ecrit pas (09/11/2026).
 *
 * Le back renvoie le dossier entier et accepte tout ce que le client lui envoie. Ces listes
 * retirent a la sortie l'instruction interne, et a l'entree tout ce que seuls les agents et le
 * moteur posent : l'etat du circuit, l'instruction, les frais, les ressources attribuees, le
 * paiement et l'autorisation. Le demandeur garde sa declaration, ses pieces, son commentaire et
 * le statut de son envoi (brouillon ou soumis).
 */
final class ChampsDuDemandeur {

    private static final Logger log = LoggerFactory.getLogger(ChampsDuDemandeur.class);

    private static final Pattern DOSSIER = Pattern.compile("Demande(Reseau|Implantation|Installateur|Aeronef|Navire|Declaratif|Ussd|Mmsi|Pq|NumeroCourt|NumeroCourtUrgence|Ispc)(Input|Output)?DTO");

    /**
     * Tenus par le moteur du circuit, pour tout le monde : le service les pose d'apres Flowable,
     * jamais d'apres le client -- un `wfProcessID` choisi ferait avancer le circuit d'un autre dossier.
     */
    static final List<String> DU_MOTEUR = List.of("wfProcessID", "activityName", "endProcess");

    /** L'instruction interne et ses acteurs : le demandeur ne les lit pas. */
    static final List<String> NON_LUS = List.of(
            "rapportTechnique", "conclusion", "commentaireFrais", "codeNatureFraisDossier", "verifications",
            "agentDecision", "assignee", "traitedBy", "sidTraitedBy", "approvedBy",
            "signataire", "signataireKcId", "signatureDirecteurDrrrs", "demandeurEnLigne");

    /** Les ressources que la DRRRS attribue : le demandeur les lit une fois le circuit termine, la decision signee. */
    static final List<String> LUES_A_LA_CLOTURE = List.of(
            "attributions", "numeroAttribue", "mmsiAttribue", "codeIspcAttribue");

    /** Ce que le demandeur n'ecrit jamais. */
    static final List<String> NON_ECRITS;

    static {
        List<String> champs = new ArrayList<>(NON_LUS);
        champs.addAll(LUES_A_LA_CLOTURE);
        champs.addAll(List.of("state", "step", "reference",
                "fraisDossier", "deviseFrais", "lignesFacturation", "redevanceAnnuelle", "redevanceImplantation",
                "redevanceInstallateur", "redevanceDistributeur", "redevanceSousDistributeur",
                "attestations", "datePaiement", "modePaiement", "referencePaiement", "preuvePaiementUuid",
                "idsPostAttachments", "labelsPostAttachments", "labelsMissingPostAttachments"));
        NON_ECRITS = List.copyOf(champs);
    }

    private ChampsDuDemandeur() {
    }

    /** Un dossier de l'un des douze types : son DTO, d'entree ou de sortie. */
    static boolean estUnDossier(Class<?> classe) {
        return classe != null && DOSSIER.matcher(classe.getSimpleName()).matches();
    }

    static BeanWrapper enveloppe(Object dossier) {
        return PropertyAccessorFactory.forBeanPropertyAccess(dossier);
    }

    /** Vide ces champs, quand le dossier les porte. */
    static void vider(BeanWrapper dossier, List<String> champs) {
        for (String champ : champs) {
            if (!dossier.isWritableProperty(champ)) {
                continue;
            }
            try {
                dossier.setPropertyValue(champ, null);
            } catch (Exception e) {
                log.warn("Champ {} non vide sur {} : {}", champ, dossier.getWrappedClass().getSimpleName(), e.toString());
            }
        }
    }
}

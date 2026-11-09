package picosoft.biz.arcep.configuration;

import org.springframework.stereotype.Component;
import picosoft.biz.arcep.client.currentuser.model.CurrentUser;

/**
 * Qui est le demandeur en ligne (decision du 09/11/2026) : le role du citoyen, sans celui des
 * agents DRRRS. Un agent qui aurait aussi le role du citoyen reste un agent. Meme regle que le
 * front (droits-drrrs.ts, estDemandeurDrrrs) ; les roles se lisent comme ailleurs
 * (CurrentUser.aLeRole : liste du kernel, sinon jeton Keycloak).
 */
@Component
public class DemandeurEnLigne {

    /** Le role du demandeur en ligne : le citoyen de l'ASI. */
    public static final String ROLE_DEMANDEUR = "can_access_module_citoyen";
    /** Le role des menus internes DRRRS : tout agent de la direction l'a. */
    public static final String ROLE_AGENT_DRRRS = "can_access_menu_drrrs_dashboard";

    private final CurrentUser currentUser;

    public DemandeurEnLigne(CurrentUser currentUser) {
        this.currentUser = currentUser;
    }

    public boolean estDemandeur() {
        return currentUser.aLeRole(ROLE_DEMANDEUR) && !currentUser.aLeRole(ROLE_AGENT_DRRRS);
    }
}

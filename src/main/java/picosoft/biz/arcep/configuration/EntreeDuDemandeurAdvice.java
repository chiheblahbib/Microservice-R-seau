package picosoft.biz.arcep.configuration;

import org.springframework.beans.BeanWrapper;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

import java.lang.reflect.Type;

/**
 * Ce que le client envoie d'un dossier DRRRS, avant que le controleur le lise (09/11/2026).
 *
 * Pour tous : l'etat du moteur (ChampsDuDemandeur.DU_MOTEUR) ne vient jamais du client.
 * Pour le demandeur en ligne : il n'ecrit que sa declaration (ChampsDuDemandeur.NON_ECRITS) --
 * ni ses frais, que le service prend alors au referentiel, ni l'etat, l'instruction ou le
 * paiement -- et son dossier est toujours depose depuis le web.
 */
@ControllerAdvice
public class EntreeDuDemandeurAdvice extends RequestBodyAdviceAdapter {

    private final DemandeurEnLigne demandeurEnLigne;

    public EntreeDuDemandeurAdvice(DemandeurEnLigne demandeurEnLigne) {
        this.demandeurEnLigne = demandeurEnLigne;
    }

    @Override
    public boolean supports(MethodParameter parametre, Type type, Class<? extends HttpMessageConverter<?>> convertisseur) {
        return type instanceof Class && ChampsDuDemandeur.estUnDossier((Class<?>) type);
    }

    @Override
    public Object afterBodyRead(Object corps, HttpInputMessage message, MethodParameter parametre, Type type,
                                Class<? extends HttpMessageConverter<?>> convertisseur) {
        BeanWrapper dossier = ChampsDuDemandeur.enveloppe(corps);
        ChampsDuDemandeur.vider(dossier, ChampsDuDemandeur.DU_MOTEUR);
        if (demandeurEnLigne.estDemandeur()) {
            ChampsDuDemandeur.vider(dossier, ChampsDuDemandeur.NON_ECRITS);
            if (dossier.isWritableProperty("web")) {
                dossier.setPropertyValue("web", Boolean.TRUE);
            }
        }
        return corps;
    }
}

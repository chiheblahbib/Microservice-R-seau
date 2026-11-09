package picosoft.biz.arcep.configuration;

import org.springframework.beans.BeanWrapper;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ce que le back renvoie d'un dossier DRRRS au demandeur en ligne (09/11/2026) : son dossier,
 * sans l'instruction interne (ChampsDuDemandeur.NON_LUS), et les ressources attribuees une fois
 * le circuit termine seulement. Les agents recoivent le dossier entier, comme avant.
 */
@ControllerAdvice
public class SortieDuDemandeurAdvice implements ResponseBodyAdvice<Object> {

    private static final Pattern CONTROLEURS = Pattern.compile("Demande(Reseau|Implantation|Installateur|Aeronef|Navire|Declaratif|Ussd|Mmsi|Pq|NumeroCourt|NumeroCourtUrgence|Ispc)Controller");

    private final DemandeurEnLigne demandeurEnLigne;

    public SortieDuDemandeurAdvice(DemandeurEnLigne demandeurEnLigne) {
        this.demandeurEnLigne = demandeurEnLigne;
    }

    @Override
    public boolean supports(MethodParameter retour, Class<? extends HttpMessageConverter<?>> convertisseur) {
        Class<?> controleur = ClassUtils.getUserClass(retour.getContainingClass());
        return CONTROLEURS.matcher(controleur.getSimpleName()).matches();
    }

    @Override
    public Object beforeBodyWrite(Object corps, MethodParameter retour, MediaType type,
                                  Class<? extends HttpMessageConverter<?>> convertisseur,
                                  ServerHttpRequest requete, ServerHttpResponse reponse) {
        if (corps == null || !demandeurEnLigne.estDemandeur()) {
            return corps;
        }
        for (Object dossier : dossiersDe(corps)) {
            if (dossier == null || !ChampsDuDemandeur.estUnDossier(dossier.getClass())) {
                continue;
            }
            BeanWrapper bw = ChampsDuDemandeur.enveloppe(dossier);
            ChampsDuDemandeur.vider(bw, ChampsDuDemandeur.NON_LUS);
            Object clos = bw.isReadableProperty("endProcess") ? bw.getPropertyValue("endProcess") : null;
            if (!Boolean.TRUE.equals(clos)) {
                ChampsDuDemandeur.vider(bw, ChampsDuDemandeur.LUES_A_LA_CLOTURE);
            }
        }
        return corps;
    }

    private static Collection<?> dossiersDe(Object corps) {
        if (corps instanceof Page) {
            return ((Page<?>) corps).getContent();
        }
        if (corps instanceof Collection) {
            return (Collection<?>) corps;
        }
        return List.of(corps);
    }
}

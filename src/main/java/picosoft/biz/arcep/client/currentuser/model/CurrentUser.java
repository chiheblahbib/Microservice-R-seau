package picosoft.biz.arcep.client.currentuser.model;


import javax.annotation.PostConstruct;
import javax.persistence.PrePersist;
import javax.persistence.PreUpdate;
import javax.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import picosoft.biz.arcep.client.kernel.intercomm.KernelInterface;
import picosoft.biz.arcep.configuration.BeanUtil;
import picosoft.biz.arcep.configuration.SecurityConstants;
import picosoft.biz.arcep.configuration.audit.Auditable;
import picosoft.biz.arcep.configuration.slf4j.Slf4jMDCFilterConfiguration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.context.annotation.RequestScope;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;


import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Predicate;

@Service
@RequestScope
public class CurrentUser {

    private String module;
    private String samaccountname;
    private Long userIdDb;
    private String displayName;
    private String token;
    private String mail;
    private String uuid;
    private String adrIp;
    private String localAddr;
    private String remoteAddr;
    private List<String> authority;
    private List<String> sid;
    private String employeId;
    private Long employeIdDb;
    private String employeSid;
    private String employeDisplayName;

    private String keycloakId;

    private String employeType;
    private String profileName;
    private String tenantId;
    private String securityKey;
    private Integer profileSecuriteLevel;
    private CurrentUser effectiveUser;
    private String stringResTrad;


    private Long agencyId;
    private String agencyName;
    private String agencyCode;

    private String regionName;
    private Long regionId;
    private String regionCode;

    private Long customerId;
    private String customerName;
    private String customerCode;

    private Long customerSiteId;
    private String customerSiteName;
    private String customerSiteCode;


    private String originePaysCode;
    private String originePaysName;
    private String organizationName;
    private String defaultLanguage;


    public Long getAgencyId() {
        return agencyId;
    }

    public void setAgencyId(Long agencyId) {
        this.agencyId = agencyId;
    }

    public Long getRegionId() {
        return regionId;
    }

    public void setRegionId(Long regionId) {
        this.regionId = regionId;
    }

    public String getRegionCode() {
        return regionCode;
    }

    public void setRegionCode(String regionCode) {
        this.regionCode = regionCode;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getEmployeType() {
        return employeType;
    }

    public void setEmployeType(String employeType) {
        this.employeType = employeType;
    }

    public String getCustomerName() {
        return customerName;
    }

    public void setCustomerName(String customerName) {
        this.customerName = customerName;
    }

    public String getCustomerCode() {
        return customerCode;
    }

    public void setCustomerCode(String customerCode) {
        this.customerCode = customerCode;
    }

    public Long getCustomerSiteId() {
        return customerSiteId;
    }

    public void setCustomerSiteId(Long customerSiteId) {
        this.customerSiteId = customerSiteId;
    }

    public String getCustomerSiteName() {
        return customerSiteName;
    }

    public void setCustomerSiteName(String customerSiteName) {
        this.customerSiteName = customerSiteName;
    }

    public String getCustomerSiteCode() {
        return customerSiteCode;
    }

    public void setCustomerSiteCode(String customerSiteCode) {
        this.customerSiteCode = customerSiteCode;
    }

    public String getOriginePaysCode() {
        return originePaysCode;
    }

    public void setOriginePaysCode(String originePaysCode) {
        this.originePaysCode = originePaysCode;
    }

    public String getOriginePaysName() {
        return originePaysName;
    }

    public void setOriginePaysName(String originePaysName) {
        this.originePaysName = originePaysName;
    }

    public String getOrganizationName() {
        return organizationName;
    }

    public void setOrganizationName(String organizationName) {
        this.organizationName = organizationName;
    }

    public String getDefaultLanguage() {
        return defaultLanguage;
    }

    public void setDefaultLanguage(String defaultLanguage) {
        this.defaultLanguage = defaultLanguage;
    }

    public String getAgencyName() {
        return agencyName;
    }

    public void setAgencyName(String agencyName) {
        this.agencyName = agencyName;
    }

    public String getAgencyCode() {
        return agencyCode;
    }

    public void setAgencyCode(String agencyCode) {
        this.agencyCode = agencyCode;
    }

    public String getRegionName() {
        return regionName;
    }

    public void setRegionName(String regionName) {
        this.regionName = regionName;
    }

    public String getModule() {
        return module;
    }

    public void setModule(String module) {
        this.module = module;
    }

    public CurrentUser getEffectiveUser() {
        return effectiveUser;
    }

    public void setEffectiveUser(CurrentUser effectiveUser) {
        this.effectiveUser = effectiveUser;
    }

    public Long getEmployeIdDb() {
        return employeIdDb;
    }

    public void setEmployeIdDb(Long employeIdDb) {
        this.employeIdDb = employeIdDb;
    }

    public String getEmployeDisplayName() {
        return employeDisplayName;
    }

    public void setEmployeDisplayName(String employeDisplayName) {
        this.employeDisplayName = employeDisplayName;
    }

    public String getSamaccountname() {
        return samaccountname;
    }

    public void setSamaccountname(String samaccountname) {
        this.samaccountname = samaccountname;
    }

    public String getMail() {
        return mail;
    }

    public void setMail(String mail) {
        this.mail = mail;
    }

    public String getLocalAddr() {
        return localAddr;
    }

    public void setLocalAddr(String localAddr) {
        this.localAddr = localAddr;
    }

    public Integer getProfileSecuriteLevel() {
        return profileSecuriteLevel;
    }

    public void setProfileSecuriteLevel(Integer profileSecuriteLevel) {
        this.profileSecuriteLevel = profileSecuriteLevel;
    }

    public String getEmployeSid() {
        return employeSid;
    }

    public void setEmployeSid(String employeSid) {
        this.employeSid = employeSid;
    }

    public String getRemoteAddr() {
        return remoteAddr;
    }

    public void setRemoteAddr(String remoteAddr) {
        this.remoteAddr = remoteAddr;
    }

    public String getUuid() {
        return uuid;
    }

    public void setUuid(String uuid) {
        this.uuid = uuid;
    }

    public String getAdrIp() {
        return adrIp;
    }

    public void setAdrIp(String adrIp) {
        this.adrIp = adrIp;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * L'auteur d'un commentaire, lisible : resolveCommentaireAuteur d'homologation
     * (AsiService) -- le nom affiche, sinon celui de l'employe, sinon le nom porte
     * par le jeton Keycloak, sinon l'identifiant de connexion. Ecrire l'identifiant
     * technique (employeSid) affichait un UUID dans la colonne « Auteur ».
     * Le kernel remplit displayName avec le login quand le profil n'a pas de nom :
     * un nom egal au login ne compte donc pas.
     */
    public String nomPourCommentaire() {
        if (estUnNom(displayName)) {
            return displayName;
        }
        if (estUnNom(employeDisplayName)) {
            return employeDisplayName;
        }
        String nomKeycloak = nomDuJetonKeycloak();
        if (estUnNom(nomKeycloak)) {
            return nomKeycloak;
        }
        return samaccountname != null ? samaccountname : displayName;
    }

    private boolean estUnNom(String nom) {
        return nom != null && !nom.isBlank() && !nom.trim().equalsIgnoreCase(samaccountname);
    }

    /**
     * Le nom de l'utilisateur dans le jeton Keycloak de la requete : claim « name »,
     * sinon prenom et nom. Le profil kernel des comptes sans nom affiche n'a que le
     * login, alors que Keycloak a le nom (scope profile). Le jeton n'est pas
     * reverifie ici : init() l'a deja fait accepter au kernel par getCurrentUser.
     */
    private String nomDuJetonKeycloak() {
        JsonNode claims = revendicationsDuJeton();
        if (claims == null) {
            return null;
        }
        String nom = claims.path("name").asText("").trim();
        if (nom.isEmpty()) {
            nom = (claims.path("given_name").asText("") + " " + claims.path("family_name").asText("")).trim();
        }
        return nom.isEmpty() ? null : nom;
    }

    /**
     * Vrai si l'utilisateur a ce role : dans la liste `authority` que rend le kernel, sinon
     * dans le jeton Keycloak de la requete (realm_access et resource_access). La casse est
     * ignoree, et un prefixe « ROLE_ » aussi. Comme pour le nom, le jeton n'est pas reverifie
     * ici : init() l'a deja fait accepter au kernel par getCurrentUser.
     */
    public boolean aLeRole(String role) {
        if (role == null || role.isBlank()) {
            return false;
        }
        String cherche = role.trim().toLowerCase();
        Predicate<String> correspond = r -> r != null
            && (r.trim().toLowerCase().equals(cherche) || r.trim().toLowerCase().equals("role_" + cherche));
        if (authority != null && authority.stream().anyMatch(correspond)) {
            return true;
        }
        JsonNode claims = revendicationsDuJeton();
        if (claims == null) {
            return false;
        }
        List<String> roles = new ArrayList<>();
        claims.path("realm_access").path("roles").forEach(r -> roles.add(r.asText()));
        claims.path("resource_access").forEach(client -> client.path("roles").forEach(r -> roles.add(r.asText())));
        return roles.stream().anyMatch(correspond);
    }

    /** Les revendications du jeton Keycloak de la requete ; null s'il n'y en a pas de lisible. */
    private JsonNode revendicationsDuJeton() {
        RequestAttributes req = RequestContextHolder.getRequestAttributes();
        if (!(req instanceof ServletRequestAttributes)) {
            return null;
        }
        String entete = ((ServletRequestAttributes) req).getRequest()
            .getHeader(SecurityConstants.HEADER_STRING_AUTHORIZATION);
        if (entete == null) {
            return null;
        }
        String[] parties = entete.replaceFirst("^Bearer ", "").split("\\.");
        if (parties.length < 2) {
            return null;
        }
        try {
            return new ObjectMapper().readTree(Base64.getUrlDecoder().decode(parties[1]));
        } catch (IllegalArgumentException | IOException e) {
            return null;
        }
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public List<String> getAuthority() {
        return authority;
    }

    public void setAuthority(List<String> authority) {
        this.authority = authority;
    }

    public List<String> getSid() {
        return sid;
    }

    public void setSid(List<String> sid) {
        this.sid = sid;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }

    public String getEmployeId() {
        return employeId;
    }

    public void setEmployeId(String employeId) {
        this.employeId = employeId;
    }

    public String getProfileName() {
        return profileName;
    }

    public void setProfileName(String profileName) {
        this.profileName = profileName;
    }

    public String getStringResTrad() {
        return stringResTrad;
    }

    public void setStringResTrad(String stringResTrad) {
        this.stringResTrad = stringResTrad;
    }

    public Long getUserIdDb() {
        return userIdDb;
    }

    public void setUserIdDb(Long userIdDb) {
        this.userIdDb = userIdDb;
    }

    public String getTenantId() {
        return tenantId;
    }

    public void setTenantId(String tenantId) {
        this.tenantId = tenantId;
    }

    public String getSecurityKey() {
        return securityKey;
    }

    public void setSecurityKey(String securityKey) {
        this.securityKey = securityKey;
    }

    public String getKeycloakId() {
        return keycloakId;
    }

    public void setKeycloakId(String keycloakId) {
        this.keycloakId = keycloakId;
    }

    @PostConstruct
    public void init() {
        KernelInterface currentuserInterface = BeanUtil.getBean(KernelInterface.class);
        RequestAttributes req = RequestContextHolder.getRequestAttributes();
        CurrentUser currentUser = currentuserInterface.getCurrentUser();
        String uuid = null;
        if (req != null) {
            HttpServletResponse response = ((ServletRequestAttributes) req).getResponse();


            if (currentUser.getUuid() == null) {
                uuid = response.getHeaders(Slf4jMDCFilterConfiguration.DEFAULT_RESPONSE_TOKEN_HEADER).toString();
                uuid = uuid.replace("[", "");
                uuid = uuid.replace("]", "");
            } else uuid = currentUser.getUuid();

        }

        this.userIdDb = currentUser.getUserIdDb();
        this.keycloakId = currentUser.getKeycloakId();
        this.tenantId = currentUser.getTenantId();
        this.securityKey = currentUser.getSecurityKey();
        this.stringResTrad = currentUser.getStringResTrad();
        this.profileName = currentUser.getProfileName();
        this.profileSecuriteLevel = currentUser.getProfileSecuriteLevel();
        this.samaccountname = currentUser.getSamaccountname();
        this.displayName = currentUser.getDisplayName();
        this.mail = currentUser.getMail();
        this.token = currentUser.getToken();
        this.uuid = uuid;
        this.module = currentUser.getModule();
        this.adrIp = currentUser.getAdrIp();
        this.localAddr = currentUser.getLocalAddr();
        this.remoteAddr = currentUser.getRemoteAddr();
        this.authority = currentUser.getAuthority();
        this.sid = currentUser.getSid();
        this.employeId = currentUser.getEmployeId();
        this.employeSid = currentUser.getEmployeSid();
        this.employeDisplayName = currentUser.getEmployeDisplayName();
        this.employeIdDb = currentUser.getEmployeIdDb();
        this.employeType = currentUser.getEmployeType();
        this.effectiveUser = currentUser.getEffectiveUser();

        this.agencyCode = currentUser.getAgencyCode();
        this.agencyId = currentUser.getAgencyId();
        this.agencyName = currentUser.getAgencyName();

        this.regionId = currentUser.getRegionId();
        this.regionCode = currentUser.getRegionCode();
        this.regionName = currentUser.getRegionName();

        this.customerSiteId = currentUser.getCustomerSiteId();
        this.customerSiteName = currentUser.getCustomerSiteName();
        this.customerSiteCode = currentUser.getCustomerSiteCode();

        this.customerId = currentUser.getCustomerId();
        this.customerCode = currentUser.getCustomerCode();
        this.customerName = currentUser.getCustomerName();
    }

    @PrePersist
    public void setLastCreate(Auditable o) {
        this.init();
        if (getSamaccountname() != null) {
            o.setSyscreatedBy(getSamaccountname());
            o.setSysupdatedBy(getSamaccountname());
        }
    }

    @PreUpdate
    public void setLastUpdate(Auditable o) {
        if (getNameCurrentUser() != null) {
            o.setSysupdatedBy(getNameCurrentUser());
        }
    }

    public String getNameCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            authentication.getName();
        }
        return null;
    }

}

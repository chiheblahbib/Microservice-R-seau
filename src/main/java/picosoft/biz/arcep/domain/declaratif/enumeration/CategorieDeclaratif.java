package picosoft.biz.arcep.domain.declaratif.enumeration;

/**
 * La categorie de l'activite declaree, d'apres l'annexe du formulaire (page 7).
 *
 * C'est elle qui fixe les montants dus : le formulaire n'a pas de rubrique de
 * categorie, mais son annexe tarife chaque activite. Decision du 22/10/2026 : le
 * deposant la choisit au formulaire, et le service arrete au depot les montants
 * FIXES de sa ligne, tenus par le referentiel (cle « DECLARATIF_ » + le nom de la
 * categorie) :
 *
 *   - les frais d'instruction de dossier (FRAIS_DOSSIER_DRRRS), toujours ;
 *   - la contrepartie financiere pour l'attribution ou le renouvellement de la
 *     declaration (CONTREPARTIE_DRRRS), quand l'annexe en fixe une ;
 *   - la redevance annuelle d'autorisation d'exploitation (REDEVANCE_DRRRS), quand
 *     l'annexe en fixe le montant ; sa premiere annuite est facturee avec le reste.
 *
 * Les contributions en pourcentage du chiffre d'affaires (3 % a la regulation, 2 %
 * au service universel, ou la redevance de 3 %) restent hors dossier : le chiffre
 * d'affaires n'est pas connu au depot.
 *
 *   Grille 1                      frais    contrepartie   redevance
 *   FOURNISSEUR_SVA            300 000         500 000      3 % du CA
 *   OPERATEUR_DONNEES          300 000         500 000      3 % du CA
 *   FOURNISSEUR_INTERNET       300 000         500 000      3 % du CA
 *   SUPPORT_TRANSMISSION       300 000         500 000      3 % du CA
 *   Grille 2
 *   KIOSQUE                      5 000               0         25 000
 *   CYBERCAFE                   10 000               0        100 000
 *   DISTRIBUTEUR_SERVICES      100 000         500 000      3 % du CA
 *   TERMINAL_GMPCS              10 000               0         50 000
 *   STATION_RADIO_TEMPORAIRE   100 000               0              0
 *   APPAREIL_RADIOELECTRIQUE   100 000               0        500 000
 *   PLATEFORME_DIFFUSION       100 000               0      3 % du CA
 *   PASSERELLE_SERVICES        100 000               0      3 % du CA
 */
public enum CategorieDeclaratif {
    FOURNISSEUR_SVA(true, false),
    OPERATEUR_DONNEES(true, false),
    FOURNISSEUR_INTERNET(true, false),
    SUPPORT_TRANSMISSION(true, false),
    KIOSQUE(false, true),
    CYBERCAFE(false, true),
    DISTRIBUTEUR_SERVICES(true, false),
    TERMINAL_GMPCS(false, true),
    STATION_RADIO_TEMPORAIRE(false, false),
    APPAREIL_RADIOELECTRIQUE(false, true),
    PLATEFORME_DIFFUSION(false, false),
    PASSERELLE_SERVICES(false, false);

    /** L'annexe fixe une contrepartie financiere a l'attribution de la declaration. */
    private final boolean contrepartie;

    /** L'annexe fixe le MONTANT de la redevance annuelle (et non un pourcentage). */
    private final boolean redevanceFixe;

    CategorieDeclaratif(boolean contrepartie, boolean redevanceFixe) {
        this.contrepartie = contrepartie;
        this.redevanceFixe = redevanceFixe;
    }

    public boolean aUneContrepartie() {
        return contrepartie;
    }

    public boolean aUneRedevanceFixe() {
        return redevanceFixe;
    }

    /** La cle des montants de cette categorie dans le referentiel. */
    public String cleReferentiel() {
        return "DECLARATIF_" + name();
    }
}

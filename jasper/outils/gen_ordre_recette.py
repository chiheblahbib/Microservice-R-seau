# Génère OrdreRecetteDrrrs.jrxml, l'ordre de recette COMMUN aux types DRRRS à circuit (Réseau,
# USSD, MMSI, PQ, Numéro Court, Numéro Court Urgences, ISPC, et depuis le 22/10/2026 les cinq
# types refaits sur le Réseau : Implantation, Installateur, Aéronef, Navire, Déclaratif), à
# partir de la fiche de facturation Réseau : même en-tête, mêmes cadres, même tableau des frais,
# même QR.
#
# Le kernel ne sait pas mettre à jour un modèle : la version qui connaît les douze types y est
# déclarée sous un nouveau nom, OrdreRecetteDrrrsTousTypes (voir le README). L'ancien modèle
# OrdreRecetteDrrrs (id 68), identique pour les sept premiers types, reste relié à leurs événements.
#
# Comme l'ordre de recette d'ASI (modèle kernel OrdredeRecette), il est établi par la
# Comptabilité à « Établir l'Ordre de Recette » ; la fiche de facturation, elle, est établie
# à l'Étude technique. Le type du dossier se lit dans `className` ; le montant en lettres est
# calculé par le modèle, puisque l'événement ne transmet que le JSON du dossier.
#   python gen_ordre_recette.py   -> écrit OrdreRecetteDrrrs.jrxml dans drrrs-back/jasper
import io, os, re, sys

JASPER = r'C:\Users\chyhe\Desktop\Arcep Original\DRRS\drrrs-back\jasper'
DEST = sys.argv[sys.argv.index('--dest') + 1] if '--dest' in sys.argv else JASPER


def un(s, old, new, n=1):
    c = s.count(old)
    assert c == n, 'attendu %d occurrence(s), trouvé %d : %r' % (n, c, old[:90])
    return s.replace(old, new)


def champ(nom, chemin, classe='java.lang.String'):
    return (f'\t<field name="{nom}" class="{classe}">\n'
            f'\t\t<property name="net.sf.jasperreports.json.field.expression" value="{chemin}"/>\n'
            f'\t\t<fieldDescription><![CDATA[{chemin}]]></fieldDescription>\n'
            f'\t</field>\n')


def variable(nom, expr, classe='java.lang.String'):
    return (f'\t<variable name="{nom}" class="{classe}">\n'
            f'\t\t<variableExpression><![CDATA[{expr}]]></variableExpression>\n'
            f'\t</variable>\n')


def retirer_cadre(s, uuid_):
    m = re.search(r'\t\t\t<frame>\n\t\t\t\t<reportElement[^\n]*uuid="%s"/>.*?\n\t\t\t</frame>\n' % re.escape(uuid_), s, re.S)
    assert m, uuid_
    return s[:m.start()] + s[m.end():]


ENTETE = '''<!--
  OrdreRecetteDrrrs : ordre de recette des frais de dossier, COMMUN aux types DRRRS à circuit
  (DemandeReseau, DemandeUssd, DemandeMmsi, DemandePq, DemandeNumeroCourt,
  DemandeNumeroCourtUrgence, DemandeIspc, DemandeImplantation, DemandeInstallateur,
  DemandeAeronef, DemandeNavire, DemandeDeclaratif). Établi par la Comptabilité à l'étape
  « Établir l'Ordre de Recette », comme l'ordre de recette d'ASI (modèle OrdredeRecette du
  kernel) ; produit par les événements OrdreRecette<Type> sur « Pour Validation ». Généré par
  outils/gen_ordre_recette.py à partir de FicheFacturationReseau.jrxml. Déclaré au kernel sous le
  nom OrdreRecetteDrrrsTousTypes (la version à sept types reste OrdreRecetteDrrrs, id 68).
  Données : le JSON du dossier (Demande<Type>OutputDTO) ; le type se lit dans `className`, la
    nature de l'implantation dans `station.natureImplantation`.
    Frais : fraisDossier (montant éventuellement ajusté à l'Étude technique), deviseFrais,
    codeNatureFraisDossier ; ou lignesFacturation[] (designation, codeNature, montant), que le
    back pose pour l'implantation (frais d'étude de dossier et redevance d'implantation).
    Montant en lettres : montantEnLettres s'il est fourni, sinon calculé par le modèle.
    Agent : agentComptable, sinon agentDecision ; signatureAgentComptable, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.
-->'''

LIBELLE_DEMANDE = '''((java.util.function.Function<String, String>) k -> {
  switch (k) {
    case "DemandeUssd": return "Demande d’attribution de codes USSD";
    case "DemandeMmsi": return "Demande de numéro d’identification du service mobile maritime (MMSI)";
    case "DemandePq": return "Demande de blocs de numéros (PQ)";
    case "DemandeNumeroCourt": return "Demande d’attribution d’un numéro court";
    case "DemandeNumeroCourtUrgence": return "Demande d’attribution d’un numéro court de service d’urgence";
    case "DemandeIspc": return "Demande d’un code ISPC (point sémaphore international)";
    case "DemandeImplantation": return "Demande d’autorisation pour l’implantation d’une station radioélectrique";
    case "DemandeInstallateur": return "Demande d’autorisation d’installateur, distributeur ou sous-distributeur d’équipements et d’infrastructures de communications électroniques";
    case "DemandeAeronef": return "Demande d’autorisation d’exploitation d’une station radioélectrique à bord d’un aéronef";
    case "DemandeNavire": return "Demande d’autorisation d’exploitation d’une station radioélectrique à bord d’un navire";
    case "DemandeDeclaratif": return "Déclaration d’activités relevant du régime déclaratif";
    default: return "Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques";
  }
}).apply($V{typeDossier})'''

DESIGNATION = '''((java.util.function.Function<String, String>) k -> {
  switch (k) {
    case "DemandeUssd": return "Frais de dossier — attribution de codes USSD";
    case "DemandeMmsi": return "Frais de dossier — attribution de numéro MMSI";
    case "DemandePq": return "Frais de dossier — attribution de bloc de numéros (PQ)";
    case "DemandeNumeroCourt": return "Frais de dossier — attribution de numéro court";
    case "DemandeNumeroCourtUrgence": return "Frais de dossier — attribution de numéro court de service d’urgence";
    case "DemandeIspc": return "Frais de dossier — attribution de code ISPC";
    case "DemandeImplantation": return "Frais d’étude de dossier";
    case "DemandeInstallateur": return "Frais de dossier — autorisation d’installateur, de distributeur ou de sous-distributeur";
    case "DemandeAeronef": return "Frais de dossier — station radioélectrique à bord d’un aéronef";
    case "DemandeNavire": return "Frais de dossier — station radioélectrique à bord d’un navire";
    case "DemandeDeclaratif": return "Frais de dossier — déclaration d’activités (régime déclaratif)";
    default: {
      String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
      return "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : "");
    }
  }
}).apply($V{typeDossier})'''

# L'implantation porte sa nature sur la station (nouvelle implantation, délocalisation,
# modification, partage d'infrastructure) ; les autres types, dans `natureDemande`.
NATURE_DEMANDE = '''"DemandeImplantation".equals($V{typeDossier})
? ($F{natureImplantation} == null ? null
   : "NOUVELLE".equals($F{natureImplantation}) ? "Nouvelle implantation"
   : "DELOCALISATION".equals($F{natureImplantation}) ? "Délocalisation"
   : "MODIFICATION".equals($F{natureImplantation}) ? "Modification"
   : "PARTAGE_INFRASTRUCTURE".equals($F{natureImplantation}) ? "Partage d’infrastructure"
   : $F{natureImplantation})
: $F{natureDemande} == null ? null
: "DemandeReseau".equals($V{typeDossier}) || $V{typeDossier}.isEmpty() ? String.valueOf($P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande}))
: "NOUVEAU".equals($F{natureDemande}) ? "Nouvelle demande"
: "MODIFICATION".equals($F{natureDemande}) ? "Modification"
: "RENOUVELLEMENT".equals($F{natureDemande}) ? "Renouvellement d’autorisation"
: $F{natureDemande}'''

# Le montant en lettres, règles traditionnelles : « vingt et un », « soixante et onze »,
# « quatre-vingts » / « quatre-vingt-un », « deux cents » / « deux cent un », « mille »
# invariable (et « deux cent mille », « quatre-vingt mille »), « deux millions ».
MONTANT_LETTRES = '''$F{montantEnLettres} != null && !$F{montantEnLettres}.trim().isEmpty() ? $F{montantEnLettres}.trim()
: $V{total} == null || $V{nombreLignes} == 0 ? null
: ((java.util.function.Function<java.math.BigDecimal, String>) m -> {
  final String[] u = {"zéro", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix",
                      "onze", "douze", "treize", "quatorze", "quinze", "seize"};
  final String[] d = {"", "", "vingt", "trente", "quarante", "cinquante", "soixante"};
  final java.util.function.IntFunction<String> dizaines = n -> {
    if (n < 17) { return u[n]; }
    if (n < 20) { return "dix-" + u[n - 10]; }
    int t = n / 10, r = n % 10;
    if (t == 7 || t == 9) {
      int reste = n - (t == 7 ? 60 : 80);
      String fin = reste < 17 ? u[reste] : "dix-" + u[reste - 10];
      return (t == 7 ? "soixante" : "quatre-vingt") + (t == 7 && reste == 11 ? " et " : "-") + fin;
    }
    if (t == 8) { return r == 0 ? "quatre-vingts" : "quatre-vingt-" + u[r]; }
    return d[t] + (r == 0 ? "" : r == 1 ? " et un" : "-" + u[r]);
  };
  final java.util.function.IntFunction<String> centaines = n -> {
    int c = n / 100, r = n % 100;
    String s = c == 0 ? "" : c == 1 ? "cent" : u[c] + " cent" + (r == 0 ? "s" : "");
    return r == 0 ? s : (s.isEmpty() ? "" : s + " ") + dizaines.apply(r);
  };
  long v = m.setScale(0, java.math.RoundingMode.HALF_UP).longValue();
  if (v <= 0) { return "zéro"; }
  final long[] unites = {1000000000L, 1000000L, 1000L};
  final String[] singulier = {"milliard", "million", "mille"};
  final String[] pluriel = {"milliards", "millions", "mille"};
  StringBuilder sb = new StringBuilder();
  for (int i = 0; i < 3; i++) {
    int q = (int) (v / unites[i]);
    v = v % unites[i];
    if (q == 0) { continue; }
    if (i == 2) {
      sb.append(q == 1 ? "mille" : centaines.apply(q).replaceAll("(cent|vingt)s$", "$1") + " mille");
    } else {
      sb.append(centaines.apply(q)).append(' ').append(q > 1 ? pluriel[i] : singulier[i]);
    }
    sb.append(' ');
  }
  if (v > 0) { sb.append(centaines.apply((int) v)); }
  String lettres = sb.toString().trim();
  // « deux millions DE francs », mais « deux millions cent francs »
  return lettres.matches(".*(million|milliard)s?") ? lettres + " de" : lettres;
}).apply($V{total}) + ("FCFA".equals($V{devise}) ? " francs CFA" : " " + $V{devise})'''

NOTE = ('N.B. : Nous vous prions de bien vouloir régler le montant ci-dessus dès réception du présent '
        'ordre de recette. Aucun paiement en espèces n’est accepté ; les règlements s’effectuent '
        'uniquement par chèque ou via Mobile Money. COMPTE BANCAIRE : CAISSE DES DÉPÔTS ET '
        'CONSIGNATIONS, Centre-Ville N° 42001 00734 14300000557 03.')


def ordre():
    s = io.open(os.path.join(JASPER, 'FicheFacturationReseau.jrxml'), encoding='utf-8').read()

    # --- en-tête, nom
    m = re.search(r'<!--.*?-->', s, re.S)
    s = s[:m.start()] + ENTETE + s[m.end():]
    s = un(s, 'name="FicheFacturationReseau"', 'name="OrdreRecetteDrrrs"')
    s = un(s, "Date d'émission imprimée sur la fiche", "Date d'émission imprimée sur l'ordre de recette")

    # --- données : la classe du dossier
    s = un(s, '\t<field name="natureReseau" class="java.lang.String">', champ('className', 'className')
           + champ('natureImplantation', 'station.natureImplantation')
           + '\t<field name="natureReseau" class="java.lang.String">')

    # --- variables : type du dossier et libellés qui en dépendent, avant `titulaire`
    nouvelles = (variable('typeDossier', '$F{className} == null ? "" : $F{className}.substring($F{className}.lastIndexOf(\'.\') + 1)')
                 + variable('libelleDemande', LIBELLE_DEMANDE)
                 + variable('designationFrais', DESIGNATION)
                 + variable('natureDemandeLibelle', NATURE_DEMANDE))
    s = un(s, '\t<variable name="titulaire" class="java.lang.String">', nouvelles + '\t<variable name="titulaire" class="java.lang.String">')
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           '''    l.put("designation", $V{designationFrais});''')
    s = un(s, '\t<variable name="agent" class="java.lang.String">', variable('montantLettres', MONTANT_LETTRES)
           + '\t<variable name="agent" class="java.lang.String">')

    # --- titre et sous-titre
    s = un(s, '<text><![CDATA[FICHE DE FACTURATION]]></text>', '<text><![CDATA[ORDRE DE RECETTE]]></text>')
    s = un(s, '<textFieldExpression><![CDATA["Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques"]]></textFieldExpression>',
           '<textFieldExpression><![CDATA[$V{libelleDemande}]]></textFieldExpression>')

    # --- 1. la partie versante
    s = un(s, '"1. REDEVABLE"', '"1. PARTIE VERSANTE"')

    # --- 2. objet : la demande et sa nature (les rubriques propres au réseau sont retirées)
    s = un(s, '"2. OBJET DE LA FACTURATION"', '"2. OBJET DE LA RECETTE"')
    s = un(s, '<textFieldExpression><![CDATA["Nature du réseau"]]></textFieldExpression>',
           '<textFieldExpression><![CDATA["Objet"]]></textFieldExpression>')
    s = un(s, '.apply($F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau})))]]>',
           '.apply($V{libelleDemande})]]>')
    s = un(s, '.apply($F{natureDemande} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande})) + ("RENOUVELLEMENT".equals($F{natureDemande})',
           '.apply($V{natureDemandeLibelle} == null ? null : $V{natureDemandeLibelle} + (("RENOUVELLEMENT".equals($F{natureDemande}) || "MODIFICATION".equals($F{natureDemande}))')
    s = retirer_cadre(s, '39a7ff5d-f7e3-4a7d-b181-528fc5ec9413')
    s = retirer_cadre(s, 'd7073fbc-c53d-4fe3-9321-5c57704265fa')
    s = un(s, '<band height="87" splitType="Prevent">', '<band height="55" splitType="Prevent">')

    # --- 3. total : montant en lettres et note de paiement
    s = un(s, '<printWhenExpression><![CDATA[$F{montantEnLettres} != null && !$F{montantEnLettres}.trim().isEmpty() && $V{nombreLignes} > 0]]></printWhenExpression>',
           '<printWhenExpression><![CDATA[$V{montantLettres} != null && $V{nombreLignes} > 0]]></printWhenExpression>')
    s = un(s, '''<textFieldExpression><![CDATA["Arrêtée la présente fiche de facturation à la somme de : <b>"
+ net.sf.jasperreports.engine.util.JRStringUtil.xmlEncode($F{montantEnLettres}.trim()) + "</b>"]]></textFieldExpression>''',
           '''<textFieldExpression><![CDATA["Arrêté le présent ordre de recette à la somme de : <b>"
+ net.sf.jasperreports.engine.util.JRStringUtil.xmlEncode($V{montantLettres}) + "</b>"
+ ($V{totalTexte} != null && !"—".equals($V{totalTexte}) ? " (" + net.sf.jasperreports.engine.util.JRStringUtil.xmlEncode($V{totalTexte}) + ")" : "")]]></textFieldExpression>''')
    m = re.search(r'(\t\t\t<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n\t\t\t\t<reportElement positionType="Float" x="12" y="85" width="531" height="14" isRemoveLineWhenBlank="true" uuid="2c34c774-1456-4ac3-b872-5c134d664756">.*?\n\t\t\t</textField>\n)', s, re.S)
    assert m
    note = ('\t\t\t<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
            '\t\t\t\t<reportElement positionType="Float" x="12" y="103" width="531" height="24" uuid="5b1e6f0e-7c55-4d0e-9b55-0c2a4e7f3a21"/>\n'
            '\t\t\t\t<box leftPadding="10" rightPadding="10"/>\n'
            '\t\t\t\t<textElement textAlignment="Justified" verticalAlignment="Middle" markup="none">\n'
            '\t\t\t\t\t<font size="7" isItalic="true"/>\n'
            '\t\t\t\t</textElement>\n'
            f'\t\t\t\t<textFieldExpression><![CDATA["{NOTE}"]]></textFieldExpression>\n'
            '\t\t\t</textField>\n')
    s = s[:m.end()] + note + s[m.end():]
    s = un(s, '<band height="103" splitType="Stretch">', '<band height="131" splitType="Stretch">')

    # --- signatures et QR
    s = un(s, '"ÉTABLIE PAR : "', '"ÉTABLI PAR : "')
    s = un(s, '"ARCEP - FICHE DE FACTURATION - DOSSIER RESEAU N "', '"ARCEP - ORDRE DE RECETTE - DOSSIER N "')

    assert 'FICHE' not in re.sub(r'<!--.*?-->', '', s, flags=re.S), 'reste un libellé de fiche'
    io.open(os.path.join(DEST, 'OrdreRecetteDrrrs.jrxml'), 'w', encoding='utf-8', newline='\n').write(s)
    print('écrit', os.path.join(DEST, 'OrdreRecetteDrrrs.jrxml'))


if __name__ == '__main__':
    ordre()

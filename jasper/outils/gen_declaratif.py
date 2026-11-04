# Génère les quatre modèles Jasper de la déclaration des activités relevant du régime déclaratif à
# partir des modèles Réseau de drrrs-back/jasper, par la même méthode que gen_navire.py : même mise
# en page, mêmes en-têtes, signatures et QR ; les rubriques propres au réseau (nature du réseau,
# types, services, sites, liaisons) sont remplacées par celles de DemandeDeclaratifOutputDTO :
# l'enregistrement et la catégorie de l'annexe, la clientèle cible, la couverture, les moyens propres
# et la tarification, les services déclarés et les infrastructures (tableaux), et les montants fixes
# de la catégorie (frais d'instruction, contrepartie financière, redevance annuelle). Le livrable est
# un certificat d'enregistrement, et non une autorisation.
#   python gen_declaratif.py            -> écrit DechargeDeclaratif, RapportTechniqueDeclaratif,
#                                          FicheFacturationDeclaratif, AttestationDeclaratif dans drrrs-back/jasper
#   python gen_declaratif.py --dest D   -> les écrit dans D
import io, os, re, sys, uuid

JASPER = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
DEST = sys.argv[sys.argv.index('--dest') + 1] if '--dest' in sys.argv else JASPER
T3, T4, T5, T6 = '\t' * 3, '\t' * 4, '\t' * 5, '\t' * 6


def lire(nom):
    return io.open(os.path.join(JASPER, nom + '.jrxml'), encoding='utf-8').read()


def un(s, old, new, n=1):
    c = s.count(old)
    assert c == n, 'attendu %d occurrence(s), trouvé %d : %r' % (n, c, old[:90])
    return s.replace(old, new)


def retirer(s, balise, nom):
    motif = re.compile(r'\t<%s name="%s"[^>]*?(?:/>|>.*?</%s>)\n' % (balise, re.escape(nom), balise), re.S)
    s2, n = motif.subn('', s, count=1)
    assert n == 1, (balise, nom)
    return s2


def champ(nom, chemin, classe='java.lang.String', tab='\t'):
    return (f'{tab}<field name="{nom}" class="{classe}">\n'
            f'{tab}\t<property name="net.sf.jasperreports.json.field.expression" value="{chemin}"/>\n'
            f'{tab}\t<fieldDescription><![CDATA[{chemin}]]></fieldDescription>\n'
            f'{tab}</field>\n')


def variable(nom, expr, classe='java.lang.String'):
    return (f'\t<variable name="{nom}" class="{classe}">\n'
            f'\t\t<variableExpression><![CDATA[{expr}]]></variableExpression>\n'
            f'\t</variable>\n')


def inserer_avant(s, repere, texte):
    i = s.index(repere)
    return s[:i] + texte + s[i:]


# ------------------------------------------------------------------ vocabulaire

# Repris de declaratif-vocabulaire.ts (TYPES_ENREGISTREMENT, TYPES_COUVERTURE, TYPES_SERVICE,
# TYPES_INFRASTRUCTURE, CATEGORIES). « AUTRE » vaut pour les services comme pour les
# infrastructures : les expressions l'impriment avec sa précision.
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle demande"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement"},
	{"NOUVELLE_DECLARATION", "Nouvelle déclaration"},
	{"MODIFICATION_CERTIFICAT", "Modification du certificat d’enregistrement"},
	{"PROVINCE", "Province"},
	{"NATIONAL", "Tout le territoire national"},
	{"FOURNISSEUR_SVA", "Fournisseur de service à valeur ajoutée"},
	{"OPERATEUR_DONNEES", "Opérateur de traitement de données"},
	{"FOURNISSEUR_INTERNET", "Fourniture de services internet sans établissement de réseaux"},
	{"SUPPORT_TRANSMISSION", "Services support de transmission"},
	{"KIOSQUE", "Kiosque ou point de vente de produits et services de communications électroniques"},
	{"CYBERCAFE", "Cybercafé, cyberespace, point wifi externe"},
	{"DISTRIBUTEUR_SERVICES", "Distributeur de services de communications électroniques"},
	{"TERMINAL_GMPCS", "Terminal GMPCS (Inmarsat, Thuraya, etc.)"},
	{"STATION_RADIO_TEMPORAIRE", "Station radio temporaire (douze mois au plus)"},
	{"APPAREIL_RADIOELECTRIQUE", "Appareil radioélectrique hors exploitation libre"},
	{"PLATEFORME_DIFFUSION", "Plateforme de diffusion multimédias"},
	{"PASSERELLE_SERVICES", "Passerelle de fourniture de services (voix, SMS) et d’applications"},
	{"TELEPHONIE_FIXE", "Téléphonie fixe"},
	{"TELEPHONIE_MOBILE", "Téléphonie mobile"},
	{"APPELS_INTERNATIONAUX", "Appels internationaux / sélection du transporteur"},
	{"TRANSIT_COLLECTE_TELEPHONIQUE", "Transit et collecte de trafic téléphonique"},
	{"TRANSIT_IP", "Transit IP"},
	{"ACCES_FIXE_INTERNET", "Accès fixe à Internet"},
	{"ACCES_MOBILE_INTERNET", "Accès mobile à Internet"},
	{"MISE_A_DISPOSITION_CONTENU", "Mise à disposition de contenu"},
	{"TRANSMISSION_DONNEES", "Transmission de données (VPN, liaisons louées, transit)"},
	{"HEBERGEMENT_SVA", "Hébergement de services à valeur ajoutée"},
	{"RADIOMESSAGERIE", "Radiomessagerie"},
	{"RENSEIGNEMENTS_TELEPHONIQUES", "Renseignements téléphoniques"},
	{"INTERNET_SANS_RESEAU", "Service Internet sans établissement de réseau"},
	{"RESEAU_PRIVE_LIAISONS_LOUEES", "Réseau privé sur liaisons louées"},
	{"SERVICES_SUPPORT_TRANSMISSION", "Services support de transmission"},
	{"TRAITEMENT_DONNEES", "Traitement des données"},
	{"EMETTEUR_FAIBLE_PUISSANCE", "Émetteur de faible puissance et faible portée"},
	{"AUTRE", "Autre"},
	{"COMPANY", "Société"},
	{"INDIVIDUAL", "Particulier"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_declaratif(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations de la déclaration (repris de declaratif-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données du dossier

# Les services (services[]) et les infrastructures (infrastructures[]) sont lus comme texte : la
# source JSON de Jasper rend alors le tableau en JSON, que les variables relisent et que les
# tableaux parcourent.
CHAMPS_DECLARATIF = (
    champ('categorie', 'categorie')
    + champ('typeEnregistrement', 'typeEnregistrement')
    + champ('numeroCertificat', 'numeroCertificat')
    + champ('clienteleGrandPublic', 'clienteleGrandPublic', 'java.lang.Boolean')
    + champ('clienteleProfessionnels', 'clienteleProfessionnels', 'java.lang.Boolean')
    + champ('clienteleOperateurs', 'clienteleOperateurs', 'java.lang.Boolean')
    + champ('typeCouverture', 'typeCouverture')
    + champ('provinces', 'provinces')
    + champ('services', 'services')
    + champ('infrastructures', 'infrastructures'))

CHAMPS_MOYENS = (
    champ('reseauCollecteHertzien', 'reseauCollecteHertzien', 'java.lang.Boolean')
    + champ('reseauCollecteFilaire', 'reseauCollecteFilaire', 'java.lang.Boolean')
    + champ('reseauCollecteDescription', 'reseauCollecteDescription')
    + champ('coeurReseauPropre', 'coeurReseauPropre', 'java.lang.Boolean')
    + champ('coeurReseauDescription', 'coeurReseauDescription')
    + champ('plateformesPropres', 'plateformesPropres', 'java.lang.Boolean')
    + champ('plateformesDescription', 'plateformesDescription')
    + champ('produitsDeGros', 'produitsDeGros', 'java.lang.Boolean')
    + champ('produitsDeGrosDescription', 'produitsDeGrosDescription')
    + champ('tarifUsagers', 'tarifUsagers'))

# Les deux montants fixes de la catégorie qui s'ajoutent aux frais d'instruction.
CHAMPS_MONTANTS = (champ('contrepartieFinanciere', 'contrepartieFinanciere', 'java.math.BigDecimal')
                   + champ('redevanceAnnuelle', 'redevanceAnnuelle', 'java.math.BigDecimal'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'


def vide(expr):
    return f'({expr} == null || {expr}.trim().isEmpty())'


def nombre(nom, champ_):
    return variable(nom, f'''((java.util.function.Function<String, Integer>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return 0; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    return n != null && n.isArray() ? n.size() : 0;
  }} catch (Exception ex) {{ return 0; }}
}}).apply($F{{{champ_}}})''', 'java.lang.Integer')


V_NB_SERVICES = nombre('nombreServices', 'services')
V_NB_INFRAS = nombre('nombreInfrastructures', 'infrastructures')

# Les services déclarés, en clair et séparés par des virgules (« Autre (précision) ») ; null sans aucun.
V_SERVICES = variable('servicesDeclares', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return null; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return null; }}
    java.util.List<String> l = new java.util.ArrayList<>();
    for ({JN} s : n) {{
      String type = s.path("typeService").asText("").trim();
      if (type.isEmpty()) {{ continue; }}
      String p = s.path("precisionAutre").asText("").trim();
      String lib = String.valueOf($P{{LIBELLES}}.getOrDefault(type, type));
      l.add("AUTRE".equals(type) && !p.isEmpty() ? "Autre (" + p + ")" : lib);
    }}
    return l.isEmpty() ? null : String.join(", ", l);
  }} catch (Exception ex) {{ return null; }}
}}).apply($F{{services}})''')

VARIABLES = [V_NB_SERVICES, V_NB_INFRAS, V_SERVICES]


def ou_tiret(expr):
    return f'((java.util.function.Function<String, String>) v -> v == null || v.trim().isEmpty() ? "—" : v).apply({expr})'


def libelle(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? null : String.valueOf($P{{LIBELLES}}.getOrDefault($F{{{champ_}}}.trim(), $F{{{champ_}}}.trim()))'


CATEGORIE = ou_tiret(libelle('categorie'))
# « Modification du certificat d’enregistrement n° 0012/CE/RD/ARCEP/2024 »
ENREGISTREMENT = ou_tiret(f'''"MODIFICATION_CERTIFICAT".equals($F{{typeEnregistrement}}) && !{vide('$F{numeroCertificat}')}
  ? "Modification du certificat d’enregistrement n° " + $F{{numeroCertificat}}.trim()
  : ({libelle('typeEnregistrement')})''')
CLIENTELE = ou_tiret('''((java.util.function.Supplier<String>) () -> {
  java.util.List<String> l = new java.util.ArrayList<>();
  if (Boolean.TRUE.equals($F{clienteleGrandPublic})) { l.add("Grand public"); }
  if (Boolean.TRUE.equals($F{clienteleProfessionnels})) { l.add("Professionnels, entreprises, administrations"); }
  if (Boolean.TRUE.equals($F{clienteleOperateurs})) { l.add("Opérateurs"); }
  return l.isEmpty() ? null : String.join(", ", l);
}).get()''')
# « Tout le territoire national », ou « Province : Estuaire, Ogooué-Maritime »
COUVERTURE = ou_tiret(f'''"NATIONAL".equals($F{{typeCouverture}}) ? "Tout le territoire national"
  : "PROVINCE".equals($F{{typeCouverture}})
    ? ({vide('$F{provinces}')} ? "Province" : "Province : " + $F{{provinces}}.trim())
    : null''')
SERVICES = ou_tiret('$V{servicesDeclares}')


def oui_non(champ_, desc):
    """« Oui — description », « Non » ou « Non renseigné »."""
    return (f'$F{{{champ_}}} == null ? "Non renseigné" : !Boolean.TRUE.equals($F{{{champ_}}}) ? "Non" : '
            f'{vide(f"$F{{{desc}}}")} ? "Oui" : "Oui — " + $F{{{desc}}}.trim()')


COLLECTE = f'''((java.util.function.Supplier<String>) () -> {{
  java.util.function.Function<Boolean, String> on = b -> b == null ? "non renseigné" : b ? "oui" : "non";
  String t = "Hertzien : " + on.apply($F{{reseauCollecteHertzien}}) + " ; filaire : " + on.apply($F{{reseauCollecteFilaire}});
  return {vide('$F{reseauCollecteDescription}')} ? t : t + " — " + $F{{reseauCollecteDescription}}.trim();
}}).get()'''
COEUR = oui_non('coeurReseauPropre', 'coeurReseauDescription')
PLATEFORMES = oui_non('plateformesPropres', 'plateformesDescription')
GROS = oui_non('produitsDeGros', 'produitsDeGrosDescription')
TARIF = ou_tiret('$F{tarifUsagers} == null ? null : $F{tarifUsagers}.trim()')


def montant(champ_, suite=''):
    """Mis en forme comme les frais de dossier du Réseau (espace fine insécable remplacée)."""
    return (rf'''String.format(java.util.Locale.FRANCE, "%,.0f", $F{{{champ_}}}).replace(' ', ' ')'''
            r''' + " " + ($F{deviseFrais} == null || "XAF".equals($F{deviseFrais}) ? "FCFA" : $F{deviseFrais})'''
            + suite)


CONTREPARTIE = montant('contrepartieFinanciere', ' + ", à l’attribution de la déclaration"')
REDEVANCE = montant('redevanceAnnuelle', ' + ", par an"')

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_DECLARATIF = 'Déclaration des activités relevant du régime déclaratif'


# ------------------------------------------------------------------ éléments de mise en page

BORD = '#BFC9D1'


def section(titre_expr, y=8):
    return (f'{T3}<textField textAdjust="StretchHeight">\n'
            f'{T4}<reportElement style="Section" positionType="Float" x="12" y="{y}" width="531" height="15" uuid="@"/>\n'
            f'{T4}<textFieldExpression><![CDATA[{titre_expr}]]></textFieldExpression>\n'
            f'{T3}</textField>\n')


def _cadre(y, contenu, print_when=None, h=16):
    if print_when:
        ref = (f'{T4}<reportElement positionType="Float" x="12" y="{y}" width="531" height="{h}" isRemoveLineWhenBlank="true" uuid="@">\n'
               f'{T5}<printWhenExpression><![CDATA[{print_when}]]></printWhenExpression>\n'
               f'{T4}</reportElement>\n')
    else:
        ref = f'{T4}<reportElement positionType="Float" x="12" y="{y}" width="531" height="{h}" uuid="@"/>\n'
    return (f'{T3}<frame>\n' + ref
            + f'{T4}<box>\n{T5}<leftPen lineWidth="1.0" lineColor="{BORD}"/>\n{T5}<rightPen lineWidth="1.0" lineColor="{BORD}"/>\n{T4}</box>\n'
            + contenu + f'{T3}</frame>\n')


def _libelle(x, w, expr):
    return (f'{T4}<textField textAdjust="StretchHeight">\n'
            f'{T5}<reportElement style="Libelle" stretchType="ContainerHeight" x="{x}" y="0" width="{w}" height="16" uuid="@"/>\n'
            f'{T5}<textFieldExpression><![CDATA[{expr}]]></textFieldExpression>\n'
            f'{T4}</textField>\n')


def _valeur(x, w, expr, gras=False):
    font = '<font isBold="true"/>' if gras else ''
    return (f'{T4}<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
            f'{T5}<reportElement style="Valeur" stretchType="ContainerHeight" x="{x}" y="0" width="{w}" height="16" uuid="@"/>\n'
            f'{T5}<textElement markup="none">{font}</textElement>\n'
            f'{T5}<textFieldExpression><![CDATA[{expr}]]></textFieldExpression>\n'
            f'{T4}</textField>\n')


def ligne(y, libelle_, valeur, gras=False, print_when=None):
    return _cadre(y, _libelle(0, 200, '"%s"' % libelle_) + _valeur(200, 331, valeur, gras), print_when)


def bande(contenu, hauteur, split='Prevent'):
    return f'\t\t<band height="{hauteur}" splitType="{split}">\n{contenu}\t\t</band>\n'


ENTETE_BANDE = re.compile(r'\t\t<band height="(\d+)" splitType="\w+">\n')


def accoler(haut, bas):
    """Une seule bande Prevent à partir de deux (voir gen_mmsi.py) : les deux blocs changent de
    page ensemble, et « bas » suit « haut » quand celui-ci s'étire."""
    mh, mb = ENTETE_BANDE.match(haut), ENTETE_BANDE.match(bas)
    hh, hb = int(mh.group(1)), int(mb.group(1))
    corps_haut = haut[mh.end():haut.rindex('\t\t</band>')]
    corps_bas = bas[mb.end():bas.rindex('\t\t</band>')]

    def descendre(m):  # éléments de premier niveau seulement : ceux des cadres restent relatifs
        balise = re.sub(r'\by="(\d+)"', lambda y: 'y="%d"' % (int(y.group(1)) + hh), m.group(0), count=1)
        if 'positionType=' not in balise:
            balise = balise.replace('<reportElement ', '<reportElement positionType="Float" ', 1)
        return balise
    corps_bas, n = re.subn(r'(?m)^\t\t\t\t<reportElement [^>]*>', descendre, corps_bas)
    assert n == len(re.findall(r'(?m)^\t\t\t<(?!/)', corps_bas)), 'un élément de premier niveau sans reportElement'
    return bande(corps_haut + corps_bas, hh + hb)


def empiler(blocs, y0=8):
    """Recalcule le y de chaque bloc (premier reportElement) les uns sous les autres."""
    y, sortie = y0, ''
    for b in blocs:
        m = re.search(r'<reportElement[^>]*?\by="(\d+)"[^>]*?\bheight="(\d+)"', b)
        b = b[:m.start(1)] + str(y) + b[m.end(1):]
        y += int(m.group(2))
        sortie += b
    return sortie, y


def cadres(band):
    return [c.lstrip('\n') + '\n' for c in re.findall(r'\n\t\t\t<frame>.*?\n\t\t\t</frame>', band, re.S)]


def bandes(s):
    i = s.index('<detail>') + len('<detail>')
    j = s.index('</detail>')
    corps = s[i:j]
    liste = re.findall(r'\t\t<band .*?</band>\n', corps, re.S)
    assert ''.join(liste).strip() == corps.strip(), 'découpage des bandes'
    return s[:i] + '\n', liste, '\t' + s[j:]


def table(y, ds, source_var, colonnes, print_when):
    """Tableau (même composant que les sites du Réseau). Le sous-jeu reçoit les libellés
    (LIBELLES) pour traduire les énumérations de ses lignes."""
    assert sum(c[1] for c in colonnes) == 531
    cols = ''
    for titre, w, expr, align, gras in colonnes:
        font = '<font isBold="true"/>' if gras else ''
        cols += (f'{T5}<jr:column width="{w}" uuid="@">\n'
                 f'{T6}<jr:columnHeader height="18">\n'
                 f'{T6}\t<staticText>\n'
                 f'{T6}\t\t<reportElement style="Entete" x="0" y="0" width="{w}" height="18" uuid="@"/>\n'
                 f'{T6}\t\t<text><![CDATA[{titre}]]></text>\n'
                 f'{T6}\t</staticText>\n'
                 f'{T6}</jr:columnHeader>\n'
                 f'{T6}<jr:detailCell height="18">\n'
                 f'{T6}\t<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
                 f'{T6}\t\t<reportElement style="Cellule" stretchType="ContainerHeight" x="0" y="0" width="{w}" height="18" uuid="@"/>\n'
                 f'{T6}\t\t<textElement textAlignment="{align}" markup="none">{font}</textElement>\n'
                 f'{T6}\t\t<textFieldExpression><![CDATA[{expr}]]></textFieldExpression>\n'
                 f'{T6}\t</textField>\n'
                 f'{T6}</jr:detailCell>\n'
                 f'{T5}</jr:column>\n')
    return (f'{T3}<componentElement>\n'
            f'{T4}<reportElement positionType="Float" x="12" y="{y}" width="531" height="36" isRemoveLineWhenBlank="true" uuid="@">\n'
            f'{T5}<property name="com.jaspersoft.studio.layout" value="com.jaspersoft.studio.editor.layout.VerticalRowLayout"/>\n'
            f'{T5}<printWhenExpression><![CDATA[{print_when}]]></printWhenExpression>\n'
            f'{T4}</reportElement>\n'
            f'{T4}<jr:table xmlns:jr="http://jasperreports.sourceforge.net/jasperreports/components" xsi:schemaLocation="http://jasperreports.sourceforge.net/jasperreports/components http://jasperreports.sourceforge.net/xsd/components.xsd">\n'
            f'{T5}<datasetRun subDataset="{ds}" uuid="@">\n'
            f'{T6}<datasetParameter name="LIBELLES">\n'
            f'{T6}\t<datasetParameterExpression><![CDATA[$P{{LIBELLES}}]]></datasetParameterExpression>\n'
            f'{T6}</datasetParameter>\n'
            f'{T6}<dataSourceExpression><![CDATA[((java.util.function.Function<String, net.sf.jasperreports.engine.JRDataSource>) t -> {{\n'
            f'    try {{\n'
            f'      net.sf.jasperreports.engine.data.JsonDataSource d = new net.sf.jasperreports.engine.data.JsonDataSource(\n'
            f'          new java.io.ByteArrayInputStream(t.getBytes(java.nio.charset.StandardCharsets.UTF_8)));\n'
            f'      d.setLocale(java.util.Locale.ROOT);\n'
            f'      return d;\n'
            f'    }} catch (net.sf.jasperreports.engine.JRException e) {{ throw new RuntimeException(e); }}\n'
            f'  }}).apply({source_var})]]></dataSourceExpression>\n'
            f'{T5}</datasetRun>\n' + cols
            + f'{T4}</jr:table>\n{T3}</componentElement>\n')


def aucun(y, texte_, print_when):
    return (f'{T3}<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
            f'{T4}<reportElement positionType="Float" x="12" y="{y}" width="531" height="14" uuid="@">\n'
            f'{T5}<printWhenExpression><![CDATA[{print_when}]]></printWhenExpression>\n'
            f'{T4}</reportElement>\n'
            f'{T4}<textElement textAlignment="Left" verticalAlignment="Middle" markup="none">\n'
            f'{T5}<font size="8" isItalic="true"/>\n'
            f'{T4}</textElement>\n'
            f'{T4}<textFieldExpression><![CDATA["{texte_}"]]></textFieldExpression>\n'
            f'{T3}</textField>\n')


def sous_dataset(nom, champs):
    corps = ''.join(champ(n, c, k, tab='\t\t') for n, c, k in champs)
    return (f'\t<subDataset name="{nom}" uuid="@">\n'
            f'\t\t<parameter name="LIBELLES" class="java.util.Map" isForPrompting="false"/>\n'
            f'{corps}\t</subDataset>\n')


# Les services déclarés (services[]) et les infrastructures (infrastructures[]), dans l'ordre du dossier.
DS_SERVICES = sous_dataset('dsServices', [('typeService', 'typeService', 'java.lang.String'),
                                          ('precisionAutre', 'precisionAutre', 'java.lang.String'),
                                          ('calendrier', 'calendrier', 'java.lang.String')])
DS_INFRAS = sous_dataset('dsInfrastructures', [('typeInfrastructure', 'typeInfrastructure', 'java.lang.String'),
                                               ('precisionDetail', 'precisionDetail', 'java.lang.String')])


def cellule(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


def cellule_libelle(champ_):
    return (f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" '
            f': String.valueOf($P{{LIBELLES}}.getOrDefault($F{{{champ_}}}.trim(), $F{{{champ_}}}.trim()))')


COLONNES_SERVICES = [
    ('N°', 26, '$V{REPORT_COUNT}', 'Center', False),
    ('Nature du service', 225, cellule_libelle('typeService'), 'Left', True),
    ('Précision', 150, cellule('precisionAutre'), 'Left', False),
    ('Calendrier de mise en service', 130, cellule('calendrier'), 'Center', False),
]
COLONNES_INFRAS = [
    ('N°', 26, '$V{REPORT_COUNT}', 'Center', False),
    ('Caractéristique', 275, cellule_libelle('typeInfrastructure'), 'Left', True),
    ('Détail', 230, cellule('precisionDetail'), 'Left', False),
]


def bande_tableau(titre_expr, ds, source, colonnes, nombre_var, aucun_texte):
    corps = (section(titre_expr, 10)
             + aucun(27, aucun_texte, f'$V{{{nombre_var}}} == 0')
             + table(25, ds, f'$F{{{source}}}', colonnes, f'$V{{{nombre_var}}} > 0'))
    return bande(corps, 62, 'Stretch')


# ------------------------------------------------------------------ communs

def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Declaratif', 'Reseau'), 'name="%s"' % nom)
    if TITRE_RESEAU in s:
        s = un(s, TITRE_RESEAU, TITRE_DECLARATIF, n=s.count(TITRE_RESEAU))
    return libelles_declaratif(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    # Le vocabulaire de la déclaration parle légitimement de réseaux (collecte, cœur de réseau,
    # liaisons louées) : seuls les restes du modèle Réseau sont interdits.
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsLiaisons', 'dsSites',
                     'DOSSIER RESEAU', 'RESEAU PRIVE', 'RÉSEAU PRIVÉ', 'Nouveau réseau', 'DU RÉSEAU', 'réseau privé',
                     'Mmsi', 'MMSI', 'Ussd', 'USSD', 'station.', 'Implantation', 'Installateur', 'eronef', 'éronef',
                     'Navire', 'navire', 'uuid="@"']:
        assert interdit not in s, (nom, interdit)
    cible = os.path.join(DEST, nom + '.jrxml')
    io.open(cible, 'w', encoding='utf-8', newline='\n').write(s)
    print(nom, '->', cible, len(s), 'caractères')


def champs_reseau_hors(s, *noms):
    for n in noms:
        s = retirer(s, 'field', n)
    return s


def avec_champs_et_variables(s, champs, variables):
    s = inserer_avant(s, '\t<variable ', champs)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargeDeclaratif

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeDeclaratif', '''
  DechargeDeclaratif : accusé de réception d'une déclaration d'activités relevant du régime
  déclaratif (DRRRS, DemandeDeclaratif), produit par l'événement kernel du même nom sur l'« Accepter »
  de la Numérotation. Même mise en page que DechargeReseau ; la ligne « Nature d'activité » du Réseau
  y porte la forme juridique et la boîte postale du formulaire ; l'objet porte l'enregistrement, la
  catégorie de l'annexe, la clientèle cible, la couverture, les services déclarés et les montants
  fixes de la catégorie (frais d'instruction, contrepartie financière, redevance annuelle). Les
  tableaux des services et des infrastructures sont au rapport technique.
  Données : le JSON du dossier (variable Flowable « data », DemandeDeclaratifOutputDTO).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_DECLARATIF + CHAMPS_MONTANTS + champ('formeJuridique', 'formeJuridique')
                                 + champ('boitePostale', 'boitePostale'), VARIABLES)
    # Une déclaration, et non une demande d'autorisation.
    s = un(s, '<![CDATA[ACCUSÉ DE RÉCEPTION DE DEMANDE]]>', '<![CDATA[ACCUSÉ DE RÉCEPTION DE DÉCLARATION]]>')
    s = un(s, '"Nous accusons bonne réception de votre demande enregistrée sous la référence ci-dessus.',
           '"Nous accusons bonne réception de votre déclaration enregistrée sous la référence ci-dessus.')
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    # 1. la ligne « Nature d'activité » du Réseau porte la forme juridique et la boîte postale.
    ident = un(b[1], '"Nature d\'activité"', '"Forme juridique"')
    ident = un(ident, '<![CDATA[$F{natureActivite}]]>', '<![CDATA[%s]]>' % ou_tiret(
        f'''((java.util.function.BiFunction<String, String, String>) (f, bp) ->
  f == null ? (bp == null ? null : bp) : (bp == null ? f : f + " — " + bp))
  .apply({vide('$F{formeJuridique}')} ? null : $F{{formeJuridique}}.trim(),
         {vide('$F{boitePostale}')} ? null : $F{{boitePostale}}.trim())'''))
    # 2. objet : l'enregistrement, la catégorie, la clientèle, la couverture, les services, puis les
    # montants fixes de la catégorie : frais d'instruction (le cadre des frais du Réseau),
    # contrepartie financière et redevance annuelle.
    objet = cadres(b[2])
    assert '"Frais de dossier"' in objet[5]
    frais = un(objet[5], '"Frais de dossier"', '"Frais d’instruction de dossier"')
    corps, y = empiler([section('"2. OBJET DE LA DÉCLARATION"'),
                        ligne(0, 'Enregistrement', ENREGISTREMENT),
                        ligne(0, 'Catégorie (annexe du formulaire)', CATEGORIE, gras=True),
                        ligne(0, 'Clientèle cible', CLIENTELE),
                        ligne(0, 'Couverture géographique', COUVERTURE),
                        ligne(0, 'Services déclarés', SERVICES),
                        frais,
                        ligne(0, 'Contrepartie financière', CONTREPARTIE, gras=True,
                              print_when='$F{contrepartieFinanciere} != null'),
                        ligne(0, 'Redevance annuelle', REDEVANCE, gras=True,
                              print_when='$F{redevanceAnnuelle} != null')])
    objet_b = bande(corps, y)
    # Sans la rubrique 3 du Réseau (ses sites), les pièces et la confirmation remontent d'un rang.
    pieces = un(b[4], '"4. PIÈCES JOINTES AU DOSSIER"', '"3. PIÈCES JOINTES AU DOSSIER"')
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER DECLARATIF N ')
    confirm = un(confirm, '"5. CONFIRMATION DE RÉCEPTION"', '"4. CONFIRMATION DE RÉCEPTION"')
    s = tete + b[0] + ident + objet_b + pieces + confirm + queue
    finir(s, 'DechargeDeclaratif')


# ------------------------------------------------------------------ RapportTechniqueDeclaratif

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueDeclaratif', '''
  RapportTechniqueDeclaratif : rapport technique d'une déclaration d'activités relevant du régime
  déclaratif (DRRRS, DemandeDeclaratif), produit par l'événement kernel du même nom sur « Pour
  Validation » de l'Étude Technique. Même mise en page que RapportTechniqueReseau : caractéristiques
  de la déclaration (enregistrement, catégorie, clientèle cible, couverture, moyens propres,
  tarification aux usagers), services déclarés (tableau), infrastructures (tableau), conclusion,
  visas. La conclusion et les visas forment une seule bande : ils changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<parameter ', DS_SERVICES + DS_INFRAS)
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_DECLARATIF + CHAMPS_MOYENS, VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DÉCLARATION"', 10),
        ligne(0, 'Enregistrement', ENREGISTREMENT),
        ligne(0, 'Catégorie (annexe du formulaire)', CATEGORIE, gras=True),
        ligne(0, 'Clientèle cible', CLIENTELE),
        ligne(0, 'Couverture géographique', COUVERTURE),
        ligne(0, 'Réseau de collecte propre', COLLECTE),
        ligne(0, 'Cœur de réseau en propre', COEUR),
        ligne(0, 'Plateformes de services en propre', PLATEFORMES),
        ligne(0, 'Recours à des produits de gros', GROS),
        ligne(0, 'Tarif appliqué aux usagers', TARIF),
    ], 10)
    services_b = bande_tableau('"2. SERVICES DÉCLARÉS (" + $V{nombreServices} + ")"', 'dsServices', 'services',
                               COLONNES_SERVICES, 'nombreServices', 'Aucun service déclaré.')
    infras_b = bande_tableau('"3. INFRASTRUCTURES DE RÉSEAU (" + $V{nombreInfrastructures} + ")"', 'dsInfrastructures',
                             'infrastructures', COLONNES_INFRAS, 'nombreInfrastructures', 'Aucune infrastructure déclarée.')
    assert '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"' in b[4]
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER DECLARATIF N ')
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = tete + b[0] + bande(caract, y) + services_b + infras_b + accoler(b[4], signes) + queue
    finir(s, 'RapportTechniqueDeclaratif')


# ------------------------------------------------------------------ FicheFacturationDeclaratif

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationDeclaratif', '''
  FicheFacturationDeclaratif : fiche de facturation d'une déclaration d'activités relevant du régime
  déclaratif (DRRRS, DemandeDeclaratif), produite par l'événement kernel du même nom sur « Pour
  Validation » de l'Étude Technique. Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeDeclaratifOutputDTO) : lignesFacturation[] (designation,
  codeNature, quantite, prixUnitaire, montant), posées par le back à l'Étude et à l'Ordre de
  recette ; montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte les montants fixes de la catégorie, facturés ensemble
  (décisions du 22/10/2026) : « Frais d'instruction de dossier » (fraisDossier, code nature
  codeNatureFraisDossier), « Contrepartie financière de la déclaration » (contrepartieFinanciere)
  et « Redevance annuelle d'exploitation » (redevanceAnnuelle).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    # Sans lignesFacturation (le back les pose a l'Etude et a l'Ordre de recette), les montants
    # fixes de la categorie.
    s = un(s, '''    if ($F{fraisDossier} == null) { return "[]"; }
    com.fasterxml.jackson.databind.node.ObjectNode l = om.createObjectNode();
    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));
    if ($F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
    l.put("quantite", java.math.BigDecimal.ONE);
    l.put("prixUnitaire", $F{fraisDossier});
    l.put("montant", $F{fraisDossier});
    return om.createArrayNode().add(l).toString();''', '''    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    if ($F{fraisDossier} != null) {
      com.fasterxml.jackson.databind.node.ObjectNode l = a.addObject();
      l.put("designation", "Frais d’instruction de dossier");
      if ($F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
      l.put("quantite", java.math.BigDecimal.ONE);
      l.put("prixUnitaire", $F{fraisDossier});
      l.put("montant", $F{fraisDossier});
    }
    if ($F{contrepartieFinanciere} != null) {
      com.fasterxml.jackson.databind.node.ObjectNode c = a.addObject();
      c.put("designation", "Contrepartie financière de la déclaration");
      c.put("quantite", java.math.BigDecimal.ONE);
      c.put("prixUnitaire", $F{contrepartieFinanciere});
      c.put("montant", $F{contrepartieFinanciere});
    }
    if ($F{redevanceAnnuelle} != null) {
      com.fasterxml.jackson.databind.node.ObjectNode r = a.addObject();
      r.put("designation", "Redevance annuelle d’exploitation");
      r.put("quantite", java.math.BigDecimal.ONE);
      r.put("prixUnitaire", $F{redevanceAnnuelle});
      r.put("montant", $F{redevanceAnnuelle});
    }
    return a.toString();''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER DECLARATIF N ')
    # Le redevable déclare une activité : il n'est pas titulaire d'une autorisation.
    s = un(s, '<![CDATA["Titulaire de l’autorisation"]]>', '<![CDATA["Déclarant"]]>')
    s = avec_champs_et_variables(s, champ('categorie', 'categorie') + champ('typeEnregistrement', 'typeEnregistrement')
                                 + champ('numeroCertificat', 'numeroCertificat') + CHAMPS_MONTANTS, [])
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    assert '"2. OBJET DE LA FACTURATION"' in b[2]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'),
                        ligne(0, 'Enregistrement', ENREGISTREMENT),
                        ligne(0, 'Catégorie (annexe du formulaire)', CATEGORIE)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationDeclaratif')


# ------------------------------------------------------------------ AttestationDeclaratif

TEXTE_JURIDIQUE = ('Le présent certificat est délivré en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise. Il atteste que les activités et services '
                   'désignés ci-dessus sont enregistrés au titre du régime déclaratif : toute modification de ces '
                   'activités, de leur couverture ou des infrastructures déclarées doit faire l’objet d’une '
                   'déclaration modificative auprès de l’ARCEP. Le titulaire règle les contributions et redevances '
                   'prévues pour sa catégorie. Le présent certificat est personnel : il ne peut être ni cédé ni '
                   'transféré. Il peut être retiré par l’ARCEP si ses conditions ne sont pas respectées.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationDeclaratif', '''
  AttestationDeclaratif : certificat d'enregistrement d'une déclaration d'activités relevant du
  régime déclaratif (DRRRS, DemandeDeclaratif), mis en page comme AttestationReseau (certificat
  d'une page), généré par l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé
  « 0084/CE/RD/ARCEP/2026 » : le certificat est rangé sur le dossier.
  Objet (enregistrement, catégorie, clientèle cible, couverture, durée de validité) et services
  enregistrés (tableau). Quand la conclusion de l'étude technique est un avis défavorable, un
  bandeau rouge sous le titre signale le certificat comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : ils changent de page ensemble.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<parameter ', DS_SERVICES)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur le certificat.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/CE/RD/ARCEP/$2"')
    s = avec_champs_et_variables(s, CHAMPS_DECLARATIF + champ('conclusion', 'conclusion'), VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"',
               '"CERTIFICAT D’ENREGISTREMENT\\nRÉGIME DÉCLARATIF"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») signale ici une étude
    # technique défavorable ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})',
                 '$F{conclusion} != null && $F{conclusion}.trim().startsWith("Avis défavorable")')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"L’étude technique conclut à un avis défavorable : certificat à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE L’ENREGISTREMENT"'),
        ligne(0, 'Enregistrement', ENREGISTREMENT),
        ligne(0, 'Catégorie (annexe du formulaire)', CATEGORIE, gras=True),
        ligne(0, 'Clientèle cible', CLIENTELE),
        ligne(0, 'Couverture géographique', COUVERTURE),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    # Les annexes des sites et des liaisons du Réseau cèdent la place aux services enregistrés.
    assert '"ANNEXE : SITES DU RÉSEAU"' in b[5] and 'dsLiaisons' in b[6]
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - CERTIFICAT D’ENREGISTREMENT N " + $V{numeroAutorisation}')
    assert 'Le présent certificat' in legal and '"Fait à : "' in signes
    s = (tete + titre + b[1] + bande(objet, y)
         + bande_tableau('"3. SERVICES ENREGISTRÉS (" + $V{nombreServices} + ")"', 'dsServices', 'services',
                         COLONNES_SERVICES, 'nombreServices', 'Aucun service déclaré.')
         + accoler(legal, signes) + queue)
    finir(s, 'AttestationDeclaratif')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

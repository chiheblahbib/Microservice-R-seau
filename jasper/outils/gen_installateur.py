# Génère les quatre modèles Jasper des installateurs, distributeurs et sous-distributeurs à partir
# des modèles Réseau de drrrs-back/jasper, par la même méthode que gen_implantation.py : même mise
# en page, mêmes en-têtes, signatures et QR ; les rubriques propres au réseau (nature du réseau,
# types, services, sites, liaisons) sont remplacées par celles de DemandeInstallateurOutputDTO :
# qualités demandées, étendue de l'activité, zone géographique, moyens déclarés et techniciens
# spécialistes (tableau, même composant que les sites du Réseau).
#   python gen_installateur.py            -> écrit DechargeInstallateur, RapportTechniqueInstallateur,
#                                            FicheFacturationInstallateur, AttestationInstallateur
#                                            dans drrrs-back/jasper
#   python gen_installateur.py --dest D   -> les écrit dans D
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

# Repris de installateur-vocabulaire.ts (NATURES_DEMANDE, TYPES_AUTORISATION, ETENDUES_ACTIVITE,
# TYPES_OUTILLAGE) ; « AUTRE » vaut pour l'étendue comme pour l'outillage, dont la précision est
# imprimée à sa place.
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle demande"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"INSTALLATEUR", "Installateur"},
	{"DISTRIBUTEUR", "Distributeur"},
	{"SOUS_DISTRIBUTEUR", "Sous-distributeur d’équipements terminaux"},
	{"TRANSMISSIONS", "Transmissions"},
	{"COMMUTATION_TELEPHONIQUE", "Commutation téléphonique"},
	{"TELEINFORMATIQUE", "Téléinformatique"},
	{"TELEMATIQUE", "Télématique"},
	{"SATELLITE", "Satellite"},
	{"FREQUENCEMETRE", "Fréquencemètre"},
	{"WATTMETRE", "Wattmètre"},
	{"TOSMETRE", "TOS mètre"},
	{"GENERATEUR_BF", "Générateur BF"},
	{"GENERATEUR_HF", "Générateur HF"},
	{"MULTIMETRE", "Multimètre"},
	{"OSCILLOSCOPE", "Oscilloscope"},
	{"ANALYSEUR", "Analyseur"},
	{"BANC_DE_MESURES", "Banc de mesures"},
	{"RADIOTELEPHONE", "Radiotéléphone"},
	{"AUTRE", "Autre"},
	{"COMPANY", "Société"},
	{"INDIVIDUAL", "Particulier"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_installateur(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du dossier d’installateur (repris de installateur-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données du dossier

# Les tableaux (qualites, etendues, outillages, techniciens) sont lus comme texte : la source JSON
# de Jasper rend alors le tableau en JSON, que les variables ci-dessous relisent.
CHAMPS_INSTALLATEUR = (
    champ('qualites', 'qualites')
    + champ('etendues', 'etendues')
    + champ('etendueAutrePrecision', 'etendueAutrePrecision')
    + champ('permanenceAccueil', 'permanenceAccueil', 'java.lang.Boolean')
    + champ('repondeurEnregistreur', 'repondeurEnregistreur', 'java.lang.Boolean')
    + champ('surfaceLocaux', 'surfaceLocaux', 'java.math.BigDecimal')
    + champ('vehicules', 'vehicules')
    + champ('outillages', 'outillages')
    + champ('zoneLibreville', 'zoneLibreville', 'java.lang.Boolean')
    + champ('autresLocalites', 'autresLocalites')
    + champ('agences', 'agences')
    + champ('activitesAnterieures', 'activitesAnterieures')
    + champ('techniciens', 'techniciens')
    + champ('formeJuridique', 'formeJuridique')
    + champ('nif', 'nif'))

# Les montants de la rubrique 11 (décisions du 22/10/2026 : redevances additionnées, première
# annuité facturée avec les frais de dossier).
CHAMPS_REDEVANCE = (champ('redevanceAnnuelle', 'redevanceAnnuelle', 'java.math.BigDecimal')
                    + champ('redevanceInstallateur', 'redevanceInstallateur', 'java.math.BigDecimal')
                    + champ('redevanceDistributeur', 'redevanceDistributeur', 'java.math.BigDecimal')
                    + champ('redevanceSousDistributeur', 'redevanceSousDistributeur', 'java.math.BigDecimal'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'


def vide(expr):
    return f'({expr} == null || {expr}.trim().isEmpty())'


def liste_json(nom, champ_, corps_element, vide_='""'):
    """Une variable texte : les éléments d'un tableau JSON, mis en forme un à un et joints par
    des virgules ; `vide_` si le tableau est absent ou vide."""
    return variable(nom, f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return {vide_}; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return {vide_}; }}
    java.util.List<String> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      {corps_element}
    }}
    return l.isEmpty() ? {vide_} : String.join(", ", l);
  }} catch (Exception ex) {{ return {vide_}; }}
}}).apply($F{{{champ_}}})''')


# « Installateur, Distributeur » : qualites[] porte des objets { qualite }.
V_QUALITES = liste_json('qualitesLibelle', 'qualites', '''String q = e.path("qualite").asText("").trim();
      if (!q.isEmpty() && !l.contains(String.valueOf($P{LIBELLES}.getOrDefault(q, q)))) { l.add(String.valueOf($P{LIBELLES}.getOrDefault(q, q))); }''')
# etendues[] porte des chaînes ; « Autre » s'imprime avec sa précision.
V_ETENDUES = liste_json('etenduesLibelle', 'etendues', '''String v = e.asText("").trim();
      if (v.isEmpty()) { continue; }
      if ("AUTRE".equals(v)) {
        l.add($F{etendueAutrePrecision} == null || $F{etendueAutrePrecision}.trim().isEmpty()
            ? "Autre" : "Autre (" + $F{etendueAutrePrecision}.trim() + ")");
      } else { l.add(String.valueOf($P{LIBELLES}.getOrDefault(v, v))); }''')
# outillages[] porte des objets { typeOutillage, designation } ; un « autre matériel » s'imprime
# par sa désignation.
V_OUTILLAGE = liste_json('outillageLibelle', 'outillages', '''String t0 = e.path("typeOutillage").asText("").trim();
      String d = e.path("designation").isNull() ? "" : e.path("designation").asText("").trim();
      if ("AUTRE".equals(t0) || t0.isEmpty()) { if (!d.isEmpty()) { l.add(d); } else if (!t0.isEmpty()) { l.add("Autre matériel"); } }
      else { l.add(String.valueOf($P{LIBELLES}.getOrDefault(t0, t0)) + (d.isEmpty() ? "" : " (" + d + ")")); }''')

V_NB_TECH = variable('nombreTechniciens', f'''((java.util.function.Function<String, Integer>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return 0; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    return n != null && n.isArray() ? n.size() : 0;
  }} catch (Exception ex) {{ return 0; }}
}}).apply($F{{techniciens}})''', 'java.lang.Integer')

VARIABLES = [V_QUALITES, V_ETENDUES, V_OUTILLAGE, V_NB_TECH]


def ou_tiret(expr):
    return f'((java.util.function.Function<String, String>) v -> v == null || v.trim().isEmpty() ? "—" : v).apply({expr})'


def texte(champ_):
    return ou_tiret(f'$F{{{champ_}}}')


QUALITES = ou_tiret('$V{qualitesLibelle}')
ETENDUES = ou_tiret('$V{etenduesLibelle}')
OUTILLAGE = ou_tiret('$V{outillageLibelle}')
# « Libreville, Port-Gentil, Franceville »
ZONE = ou_tiret(f'''((java.util.function.Supplier<String>) () -> {{
  java.util.List<String> l = new java.util.ArrayList<>();
  if (Boolean.TRUE.equals($F{{zoneLibreville}})) {{ l.add("Libreville"); }}
  if (!{vide('$F{autresLocalites}')}) {{ l.add($F{{autresLocalites}}.trim()); }}
  return String.join(", ", l);
}}).get()''')


def oui_non(champ_):
    return f'($F{{{champ_}}} == null ? "non renseigné" : Boolean.TRUE.equals($F{{{champ_}}}) ? "oui" : "non")'


RENSEIGNEMENTS = (f'"Permanence d’accueil pendant les heures d’ouverture : " + {oui_non("permanenceAccueil")}'
                  f' + " ; répondeur en dehors des heures d’ouverture : " + {oui_non("repondeurEnregistreur")}')
SURFACE = ('$F{surfaceLocaux} == null ? "—" : new java.text.DecimalFormat("#,##0.##", '
           'java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE)).format($F{surfaceLocaux}) + " m²"')
# « SARL — NIF 0123456 A »
FORME_NIF = ou_tiret('''((java.util.function.BiFunction<String, String, String>) (f, n) -> {
  String a = f == null ? "" : f.trim();
  String b = n == null ? "" : n.trim();
  return a.isEmpty() && b.isEmpty() ? null : a.isEmpty() ? "NIF " + b : b.isEmpty() ? a : a + " — NIF " + b;
}).apply($F{formeJuridique}, $F{nif})''')


def montant(expr):
    """Mis en forme comme les frais de dossier du Réseau (espace fine insécable remplacée)."""
    return (f'String.format(java.util.Locale.FRANCE, "%,.0f", {expr}).replace(\'\\u202F\', \'\\u00A0\')'
            f' + " " + ($F{{deviseFrais}} == null || "XAF".equals($F{{deviseFrais}}) ? "FCFA" : $F{{deviseFrais}})')


REDEVANCE = montant('$F{redevanceAnnuelle}') + ' + " par an, facturée après validation du dossier"'
TECHNICIENS_DECLARES = ('$V{nombreTechniciens} == 0 ? "Aucun" : $V{nombreTechniciens} + " technicien"'
                        ' + ($V{nombreTechniciens} > 1 ? "s" : "")')

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_INSTALLATEUR = 'Demande d’autorisation d’installateur, distributeur ou sous-distributeur d’équipements de communications électroniques'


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
    """Tableau (même composant que les sites du Réseau)."""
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
    return f'\t<subDataset name="{nom}" uuid="@">\n{corps}\t</subDataset>\n'


# Les techniciens spécialistes (techniciens[]), dans l'ordre du dossier.
DS_TECHNICIENS = sous_dataset('dsTechniciens', [('nom', 'nom', 'java.lang.String'),
                                                ('qualification', 'qualification', 'java.lang.String'),
                                                ('experience', 'experience', 'java.lang.String'),
                                                ('fonction', 'fonction', 'java.lang.String')])


def cellule(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


COLONNES_TECHNICIENS = [
    ('N°', 26, '$V{REPORT_COUNT}', 'Center', False),
    ('Nom', 150, cellule('nom'), 'Left', True),
    ('Qualification', 130, cellule('qualification'), 'Left', False),
    ('Expérience professionnelle', 130, cellule('experience'), 'Left', False),
    ('Fonction', 95, cellule('fonction'), 'Left', False),
]


def bande_techniciens(titre_expr):
    corps = (section(titre_expr, 10)
             + aucun(27, 'Aucun technicien spécialiste déclaré.', '$V{nombreTechniciens} == 0')
             + table(25, 'dsTechniciens', '$F{techniciens}', COLONNES_TECHNICIENS, '$V{nombreTechniciens} > 0'))
    return bande(corps, 62, 'Stretch')


# ------------------------------------------------------------------ communs

def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Installateur', 'Reseau'), 'name="%s"' % nom)
    if TITRE_RESEAU in s:
        s = un(s, TITRE_RESEAU, TITRE_INSTALLATEUR, n=s.count(TITRE_RESEAU))
    return libelles_installateur(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsLiaisons', 'dsSites', 'RESEAU',
                     'natureActivite', 'Mmsi', 'MMSI', 'Ussd', 'USSD', 'station.', 'Implantation', 'uuid="@"']:
        assert interdit not in s, (nom, interdit)
    # Hors du commentaire d'en-tête (qui nomme le modèle Réseau d'origine), plus aucun « réseau ».
    reste = [m.group(0) for m in re.finditer(r'(?i)r[ée]seau', re.sub(r'<!--.*?-->', '', s, count=1, flags=re.S))]
    assert not reste, (nom, reste)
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


def nature_demande(cadre):
    """Le cadre « Nature de la demande » du Réseau, aux cases « Nouveau réseau » / « Modification »
    / « Renouvellement » : la première devient « Nouvelle demande »."""
    return un(cadre, 'Nouveau réseau', 'Nouvelle demande')


# ------------------------------------------------------------------ DechargeInstallateur

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeInstallateur', '''
  DechargeInstallateur : accusé de réception d'une demande d'autorisation d'installateur, distributeur
  ou sous-distributeur d'équipements de communications électroniques (DRRRS, DemandeInstallateur),
  produit par l'événement kernel du même nom sur l'« Accepter » de la Numérotation. Même mise en page
  que DechargeReseau ; l'objet porte la nature de la demande, les qualités demandées, l'étendue de
  l'activité, la zone géographique, le nombre de techniciens spécialistes déclarés, les frais de
  dossier et la redevance annuelle (première annuité facturée après validation du dossier). Le
  tableau des techniciens est au rapport technique : ici, il ferait passer la confirmation de
  réception en page 2.
  Données : le JSON du dossier (variable Flowable « data », DemandeInstallateurOutputDTO).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_INSTALLATEUR + CHAMPS_REDEVANCE, VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    # 1. la ligne « Nature d'activité » du Réseau porte ici la forme juridique et le NIF du formulaire.
    ident = un(b[1], '"Nature d\'activité"', '"Forme juridique"')
    ident = un(ident, '<![CDATA[$F{natureActivite}]]>', '<![CDATA[%s]]>' % FORME_NIF)
    # 2. objet : nature de la demande, qualités, étendue, zone, puis les montants de la rubrique 11.
    objet = cadres(b[2])
    assert '"Frais de dossier"' in objet[5] and 'Autorisation échue' in objet[2]
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'),
                        nature_demande(objet[1]), objet[2],
                        ligne(0, 'Qualité(s) demandée(s)', QUALITES, gras=True),
                        ligne(0, 'Étendue de l’activité', ETENDUES),
                        ligne(0, 'Zone géographique', ZONE),
                        ligne(0, 'Techniciens spécialistes déclarés', TECHNICIENS_DECLARES),
                        objet[5],
                        ligne(0, 'Redevance annuelle', REDEVANCE, gras=True,
                              print_when='$F{redevanceAnnuelle} != null')])
    objet_b = bande(corps, y)
    # Sans la rubrique 3 du Réseau (ses sites), les pièces et la confirmation remontent d'un rang.
    pieces = un(b[4], '"4. PIÈCES JOINTES AU DOSSIER"', '"3. PIÈCES JOINTES AU DOSSIER"')
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER INSTALLATEUR N ')
    confirm = un(confirm, '"5. CONFIRMATION DE RÉCEPTION"', '"4. CONFIRMATION DE RÉCEPTION"')
    s = tete + b[0] + ident + objet_b + pieces + confirm + queue
    finir(s, 'DechargeInstallateur')


# ------------------------------------------------------------------ RapportTechniqueInstallateur

def activite(nature, y0=10):
    """La rubrique « activité sollicitée » du rapport : ce que l'étude technique a examiné."""
    return empiler([
        section('"1. ACTIVITÉ SOLLICITÉE ET MOYENS DÉCLARÉS"', 10),
        nature,
        ligne(0, 'Qualité(s) demandée(s)', QUALITES, gras=True),
        ligne(0, 'Étendue de l’activité', ETENDUES),
        ligne(0, 'Zone géographique', ZONE),
        ligne(0, 'Agences assurant un service permanent local', texte('agences'),
              print_when='!' + vide('$F{agences}')),
        ligne(0, 'Accueil de la clientèle', RENSEIGNEMENTS),
        ligne(0, 'Surface des locaux réservés à l’activité', SURFACE),
        ligne(0, 'Véhicules', texte('vehicules')),
        ligne(0, 'Outillage professionnel', OUTILLAGE),
        ligne(0, 'Activités antérieures en communications électroniques', texte('activitesAnterieures')),
    ], y0)


def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueInstallateur', '''
  RapportTechniqueInstallateur : rapport technique d'une demande d'autorisation d'installateur,
  distributeur ou sous-distributeur (DRRRS, DemandeInstallateur), produit par l'événement kernel du
  même nom sur « Pour Validation » de l'Étude Technique. Même mise en page que RapportTechniqueReseau :
  activité sollicitée et moyens déclarés (nature de la demande, qualités, étendue, zone, accueil,
  locaux, véhicules, outillage, activités antérieures), techniciens spécialistes (tableau), conclusion,
  visas. La conclusion et les visas forment une seule bande : ils changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<parameter ', DS_TECHNICIENS)
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_INSTALLATEUR, VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    nature = cadres(b[1])[1]
    assert '"Nature de la demande"' in nature
    act, y = activite(nature)
    tech_b = bande_techniciens('"2. TECHNICIENS SPÉCIALISTES DE LA PROFESSION (" + $V{nombreTechniciens} + ")"')
    conclusion = un(b[4], '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"', '"3. CONCLUSION DE L’ÉTUDE TECHNIQUE"')
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER INSTALLATEUR N ')
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = tete + b[0] + bande(act, y) + tech_b + accoler(conclusion, signes) + queue
    finir(s, 'RapportTechniqueInstallateur')


# ------------------------------------------------------------------ FicheFacturationInstallateur

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationInstallateur', '''
  FicheFacturationInstallateur : fiche de facturation d'une demande d'autorisation d'installateur,
  distributeur ou sous-distributeur (DRRRS, DemandeInstallateur), produite par l'événement kernel du
  même nom sur « Pour Validation » de l'Étude Technique. Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeInstallateurOutputDTO) : lignesFacturation[] (designation,
  codeNature, quantite, prixUnitaire, montant), posées par le back à l'Étude et à l'Ordre de
  recette ; montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte les postes de la rubrique 11 du formulaire : « Frais de
  dossier » (fraisDossier, code nature codeNatureFraisDossier), puis la première annuité de la
  redevance de chaque qualité demandée (redevanceInstallateur, redevanceDistributeur,
  redevanceSousDistributeur), décisions du 22/10/2026.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    # Sans lignesFacturation (le back les pose à l'Étude et à l'Ordre de recette), les postes de la
    # rubrique 11 : frais de dossier, puis une redevance annuelle par qualité.
    s = un(s, '''    if ($F{fraisDossier} == null) { return "[]"; }
    com.fasterxml.jackson.databind.node.ObjectNode l = om.createObjectNode();
    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));
    if ($F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
    l.put("quantite", java.math.BigDecimal.ONE);
    l.put("prixUnitaire", $F{fraisDossier});
    l.put("montant", $F{fraisDossier});
    return om.createArrayNode().add(l).toString();''', '''    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    String[] designations = {"Frais de dossier", "Redevance annuelle — installateur",
        "Redevance annuelle — distributeur", "Redevance annuelle — sous-distributeur"};
    java.math.BigDecimal[] montants = {$F{fraisDossier}, $F{redevanceInstallateur},
        $F{redevanceDistributeur}, $F{redevanceSousDistributeur}};
    for (int i = 0; i < montants.length; i++) {
      if (montants[i] == null) { continue; }
      com.fasterxml.jackson.databind.node.ObjectNode l = a.addObject();
      l.put("designation", designations[i]);
      if (i == 0 && $F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
      l.put("quantite", java.math.BigDecimal.ONE);
      l.put("prixUnitaire", montants[i]);
      l.put("montant", montants[i]);
    }
    return a.toString();''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER INSTALLATEUR N ')
    s = avec_champs_et_variables(s, champ('qualites', 'qualites') + CHAMPS_REDEVANCE, [V_QUALITES])
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    assert '"2. OBJET DE LA FACTURATION"' in b[2]
    nature = cadres(b[2])[1]
    assert '"Nature de la demande"' in nature
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'),
                        nature,
                        ligne(0, 'Qualité(s) demandée(s)', QUALITES)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationInstallateur')


# ------------------------------------------------------------------ AttestationInstallateur

TEXTE_JURIDIQUE = ('La présente autorisation est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise. Elle permet au titulaire d’exercer, dans la zone '
                   'géographique désignée ci-dessus, l’activité correspondant aux qualités qui y figurent, avec les moyens '
                   'humains et matériels déclarés dans sa demande : toute modification de ces moyens est portée à la '
                   'connaissance de l’ARCEP. Le titulaire s’acquitte chaque année de la redevance annuelle attachée à ces '
                   'qualités. La présente autorisation est personnelle : elle ne peut être ni cédée ni transférée. Elle peut '
                   'être retirée par l’ARCEP si ses conditions ne sont pas respectées.')

# « AUTORISATION D’INSTALLATEUR ET DE DISTRIBUTEUR » : d' devant une voyelle, de devant une consonne.
TITRE = f'''((java.util.function.Function<String, String>) t -> {{
  java.util.List<String> l = new java.util.ArrayList<>();
  try {{
    {JN} n = t == null || t.trim().isEmpty() ? null : new {OM}().readTree(t);
    if (n != null && n.isArray()) {{
      for (String q : new String[] {{"INSTALLATEUR", "DISTRIBUTEUR", "SOUS_DISTRIBUTEUR"}}) {{
        for ({JN} e : n) {{
          if (q.equals(e.path("qualite").asText(""))) {{
            l.add("INSTALLATEUR".equals(q) ? "D’INSTALLATEUR" : "DISTRIBUTEUR".equals(q) ? "DE DISTRIBUTEUR" : "DE SOUS-DISTRIBUTEUR");
            break;
          }}
        }}
      }}
    }}
  }} catch (Exception ex) {{ l.clear(); }}
  // Trois qualités ne tiennent pas sur une ligne : la troisième passe à la suivante, entière.
  String qualites = l.isEmpty() ? "D’INSTALLATEUR OU DE DISTRIBUTEUR"
      : l.size() == 1 ? l.get(0)
      : l.size() == 2 ? l.get(0) + " ET " + l.get(1)
      : l.get(0) + ", " + l.get(1) + "\\nET " + l.get(2);
  return "AUTORISATION " + qualites + "\\nD’ÉQUIPEMENTS DE COMMUNICATIONS ÉLECTRONIQUES";
}}).apply($F{{qualites}})'''


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationInstallateur', '''
  AttestationInstallateur : autorisation d'installateur, distributeur ou sous-distributeur
  d'équipements de communications électroniques (DRRRS, DemandeInstallateur), mise en page comme
  AttestationReseau (certificat d'une page), générée par l'écran aux signatures. Le titre nomme les
  qualités autorisées (« AUTORISATION D'INSTALLATEUR ET DE DISTRIBUTEUR »).
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé
  « 0084/AUT/INST/ARCEP/2026 » : l'autorisation est rangée sur le dossier.
  Objet : nature de la demande, qualités, étendue de l'activité, zone géographique, durée de
  validité. Quand la conclusion de l'étude technique est un avis défavorable, un bandeau rouge sous
  le titre signale la décision comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : ils changent de page ensemble.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur l’autorisation.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/AUT/INST/ARCEP/$2"')
    s = avec_champs_et_variables(s, CHAMPS_INSTALLATEUR + champ('conclusion', 'conclusion'), VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '<![CDATA["AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"]]>',
               '<![CDATA[%s]]>' % TITRE)
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») signale ici une étude
    # technique défavorable ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})',
                 '$F{conclusion} != null && $F{conclusion}.trim().startsWith("Avis défavorable")')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"L’étude technique conclut à un avis défavorable : autorisation à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    nature = cadres(b[2])[0]
    assert '"Nature de la demande"' in nature
    objet, y = empiler([
        section('"2. OBJET DE L’AUTORISATION"'),
        nature,
        ligne(0, 'Qualité(s) autorisée(s)', QUALITES, gras=True),
        ligne(0, 'Étendue de l’activité', ETENDUES),
        ligne(0, 'Zone géographique', ZONE),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    # Les annexes des sites et des liaisons du Réseau disparaissent.
    assert '"ANNEXE : SITES DU RÉSEAU"' in b[5] and 'dsLiaisons' in b[6]
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - AUTORISATION INSTALLATEUR N " + $V{numeroAutorisation}')
    assert 'La présente autorisation' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y) + accoler(legal, signes) + queue
    finir(s, 'AttestationInstallateur')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

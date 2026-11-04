# Génère les quatre modèles Jasper de la station radioélectrique à bord d'un navire à partir des
# modèles Réseau de drrrs-back/jasper, par la même méthode que gen_aeronef.py : même mise en page,
# mêmes en-têtes, signatures et QR ; les rubriques propres au réseau (nature du réseau, types,
# services, sites, liaisons) sont remplacées par celles de DemandeNavireOutputDTO : le navire (nom,
# immatriculation, situation antérieure), le lieu d'implantation et la station, le trafic à écouler,
# les équipements de bord (tableau, colonne AIS / ASN comprise) et les deux postes de l'annexe
# tarifaire (frais de dossier, redevance annuelle), comme à l'implantation.
#   python gen_navire.py            -> écrit DechargeNavire, RapportTechniqueNavire,
#                                      FicheFacturationNavire, AttestationNavire dans drrrs-back/jasper
#   python gen_navire.py --dest D   -> les écrit dans D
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

# Repris de navire-vocabulaire.ts (NATURES_DEMANDE, MOTIFS_IMPLANTATION, TYPES_STATION).
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle demande"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"CREATION", "Création"},
	{"EXTENSION", "Extension"},
	{"AUTRE", "Autre"},
	{"SATELLITE", "Satellite"},
	{"HERTZIENNE", "Hertzienne"},
	{"COMPANY", "Société"},
	{"INDIVIDUAL", "Particulier"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_navire(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du dossier de navire (repris de navire-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données du dossier

# Les équipements (equipements[]) et les autorisations déjà obtenues (autorisationsAnterieures[])
# sont lus comme texte : la source JSON de Jasper rend alors le tableau en JSON, que les variables
# relisent et que le tableau des équipements parcourt.
CHAMPS_NAVIRE = (
    champ('nomNavire', 'nomNavire')
    + champ('immatriculationNavire', 'immatriculationNavire')
    + champ('possedaitNavireRadio', 'possedaitNavireRadio', 'java.lang.Boolean')
    + champ('numeroAutorisation', 'numeroAutorisation')
    + champ('autorisationsAnterieures', 'autorisationsAnterieures')
    + champ('province', 'province')
    + champ('localite', 'localite')
    + champ('quartier', 'quartier')
    + champ('latitude', 'latitude', 'java.math.BigDecimal')
    + champ('longitude', 'longitude', 'java.math.BigDecimal')
    + champ('motifImplantation', 'motifImplantation')
    + champ('motifImplantationPrecision', 'motifImplantationPrecision')
    + champ('typeStation', 'typeStation')
    + champ('typeStationPrecision', 'typeStationPrecision')
    + champ('bandeFrequencesExploitee', 'bandeFrequencesExploitee')
    + champ('traficVoix', 'traficVoix', 'java.lang.Boolean')
    + champ('traficDonnees', 'traficDonnees', 'java.lang.Boolean')
    + champ('traficAutres', 'traficAutres', 'java.lang.Boolean')
    + champ('traficAutresPrecision', 'traficAutresPrecision')
    + champ('traficNational', 'traficNational', 'java.lang.Boolean')
    + champ('traficInternational', 'traficInternational', 'java.lang.Boolean')
    + champ('equipements', 'equipements'))

# La redevance annuelle de l'annexe tarifaire (700 000 FCFA, payable après le jugement de conformité).
CHAMP_REDEVANCE = champ('redevanceAnnuelle', 'redevanceAnnuelle', 'java.math.BigDecimal')

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'


def vide(expr):
    return f'({expr} == null || {expr}.trim().isEmpty())'


V_NB_EQUIP = variable('nombreEquipements', f'''((java.util.function.Function<String, Integer>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return 0; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    return n != null && n.isArray() ? n.size() : 0;
  }} catch (Exception ex) {{ return 0; }}
}}).apply($F{{equipements}})''', 'java.lang.Integer')

# Les références des autorisations déjà obtenues (rubrique 4), séparées par des virgules ; null sans aucune.
V_AUTORISATIONS = variable('autorisationsLibelle', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return null; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return null; }}
    java.util.List<String> refs = new java.util.ArrayList<>();
    for ({JN} a : n) {{
      String r = a.path("reference").asText("").trim();
      if (!r.isEmpty()) {{ refs.add(r); }}
    }}
    return refs.isEmpty() ? null : String.join(", ", refs);
  }} catch (Exception ex) {{ return null; }}
}}).apply($F{{autorisationsAnterieures}})''')

VARIABLES = [V_NB_EQUIP, V_AUTORISATIONS]


def ou_tiret(expr):
    return f'((java.util.function.Function<String, String>) v -> v == null || v.trim().isEmpty() ? "—" : v).apply({expr})'


def libelle(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? null : String.valueOf($P{{LIBELLES}}.getOrDefault($F{{{champ_}}}.trim(), $F{{{champ_}}}.trim()))'


def avec_precision(champ_, precision):
    """Le libellé d'une énumération ; « Autre (précision) » quand AUTRE porte sa précision."""
    return ou_tiret(f'''((java.util.function.BiFunction<String, String, String>) (l, p) ->
  l == null ? null : ("AUTRE".equals($F{{{champ_}}} == null ? null : $F{{{champ_}}}.trim()) && p != null && !p.trim().isEmpty()
                      ? l + " (" + p.trim() + ")" : l))
  .apply({libelle(champ_)}, $F{{{precision}}})''')


NOM_NAVIRE = ou_tiret('$F{nomNavire} == null ? null : $F{nomNavire}.trim()')
IMMATRICULATION = ou_tiret('$F{immatriculationNavire} == null ? null : $F{immatriculationNavire}.trim()')
# « MV OGOOUÉ STAR — immatriculation GA-POG-0457 » : une seule ligne à la décharge, qui doit tenir
# sur une page avec ses dix lignes d'objet.
NAVIRE = ou_tiret(f'''((java.util.function.BiFunction<String, String, String>) (n, i) ->
  n == null ? (i == null ? null : "Immatriculation " + i) : (i == null ? n : n + " — immatriculation " + i))
  .apply({vide('$F{nomNavire}')} ? null : $F{{nomNavire}}.trim(),
         {vide('$F{immatriculationNavire}')} ? null : $F{{immatriculationNavire}}.trim())''')
# « Oui — autorisation n° 0012/AUT/NAV/ARCEP/2022 »
SITUATION = f'''$F{{possedaitNavireRadio}} == null ? "Non renseigné" :
  !Boolean.TRUE.equals($F{{possedaitNavireRadio}}) ? "Non" :
  {vide('$F{numeroAutorisation}')} ? "Oui" : "Oui — autorisation n° " + $F{{numeroAutorisation}}.trim()'''
AUTORISATIONS = ou_tiret('$V{autorisationsLibelle}')
# « Port-Gentil, Port môle (Ogooué-Maritime) »
LIEU = ou_tiret(f'''((java.util.function.Supplier<String>) () -> {{
  java.util.List<String> l = new java.util.ArrayList<>();
  if (!{vide('$F{localite}')}) {{ l.add($F{{localite}}.trim()); }}
  if (!{vide('$F{quartier}')}) {{ l.add($F{{quartier}}.trim()); }}
  String p = {vide('$F{province}')} ? null : $F{{province}}.trim();
  String t = String.join(", ", l);
  return t.isEmpty() ? p : (p == null ? t : t + " (" + p + ")");
}}).get()''')
# « Latitude -0,716667 ; longitude 8,783333 », en degrés décimaux comme la saisie.
COORDONNEES = ou_tiret('''((java.util.function.BiFunction<java.math.BigDecimal, java.math.BigDecimal, String>) (la, lo) -> {
  java.util.List<String> l = new java.util.ArrayList<>();
  if (la != null) { l.add("latitude " + String.format(java.util.Locale.FRANCE, "%.6f", la)); }
  if (lo != null) { l.add("longitude " + String.format(java.util.Locale.FRANCE, "%.6f", lo)); }
  if (l.isEmpty()) { return null; }
  String t = String.join(" ; ", l);
  return t.substring(0, 1).toUpperCase() + t.substring(1) + " (degrés décimaux)";
}).apply($F{latitude}, $F{longitude})''')
MOTIF = avec_precision('motifImplantation', 'motifImplantationPrecision')
TYPE_STATION = avec_precision('typeStation', 'typeStationPrecision')
BANDE = ou_tiret('$F{bandeFrequencesExploitee} == null ? null : $F{bandeFrequencesExploitee}.trim()')
# « Satellite — bande 1 525-1 559 MHz »
STATION = ou_tiret(f'''((java.util.function.BiFunction<String, String, String>) (t, b) ->
  t == null || "—".equals(t) ? b : (b == null ? t : t + " — bande " + b))
  .apply({TYPE_STATION}, {vide('$F{bandeFrequencesExploitee}')} ? null : $F{{bandeFrequencesExploitee}}.trim())''')
# « Voix, Données — trafic national et international »
TRAFIC = ou_tiret(f'''((java.util.function.Supplier<String>) () -> {{
  java.util.List<String> types = new java.util.ArrayList<>();
  if (Boolean.TRUE.equals($F{{traficVoix}})) {{ types.add("Voix"); }}
  if (Boolean.TRUE.equals($F{{traficDonnees}})) {{ types.add("Données"); }}
  if (Boolean.TRUE.equals($F{{traficAutres}})) {{
    types.add({vide('$F{traficAutresPrecision}')} ? "Autres" : "Autres (" + $F{{traficAutresPrecision}}.trim() + ")");
  }}
  java.util.List<String> nature = new java.util.ArrayList<>();
  if (Boolean.TRUE.equals($F{{traficNational}})) {{ nature.add("national"); }}
  if (Boolean.TRUE.equals($F{{traficInternational}})) {{ nature.add("international"); }}
  String t = String.join(", ", types);
  String n = nature.isEmpty() ? "" : "trafic " + String.join(" et ", nature);
  return t.isEmpty() ? (n.isEmpty() ? null : n.substring(0, 1).toUpperCase() + n.substring(1))
       : (n.isEmpty() ? t : t + " — " + n);
}}).get()''')
EQUIPEMENTS_DECLARES = ('$V{nombreEquipements} == 0 ? "Aucun" : $V{nombreEquipements} + " équipement"'
                        ' + ($V{nombreEquipements} > 1 ? "s" : "")')
# Mise en forme des frais de dossier du Réseau (espace fine insécable remplacée).
REDEVANCE = (r'''String.format(java.util.Locale.FRANCE, "%,.0f", $F{redevanceAnnuelle}).replace(' ', ' ')'''
             r''' + " " + ($F{deviseFrais} == null || "XAF".equals($F{deviseFrais}) ? "FCFA" : $F{deviseFrais})'''
             r''' + ", payable après que l’ARCEP a jugé le dossier conforme"''')

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_NAVIRE = 'Demande d’autorisation d’exploitation d’une station radioélectrique à bord d’un navire'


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


# Les équipements de bord (equipements[]), dans l'ordre du dossier, AIS / ASN compris.
DS_EQUIPEMENTS = sous_dataset('dsEquipements', [('designation', 'designation', 'java.lang.String'),
                                                ('marque', 'marque', 'java.lang.String'),
                                                ('typeMateriel', 'typeMateriel', 'java.lang.String'),
                                                ('puissance', 'puissance', 'java.lang.String'),
                                                ('bandesFrequences', 'bandesFrequences', 'java.lang.String'),
                                                ('aisAsn', 'aisAsn', 'java.lang.String')])


def cellule(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


COLONNES_EQUIPEMENTS = [
    ('N°', 26, '$V{REPORT_COUNT}', 'Center', False),
    ('Désignation du matériel', 125, cellule('designation'), 'Left', True),
    ('Marque', 75, cellule('marque'), 'Left', False),
    ('Type', 75, cellule('typeMateriel'), 'Left', False),
    ('Puissance', 60, cellule('puissance'), 'Center', False),
    ('Bandes de fréquences', 95, cellule('bandesFrequences'), 'Center', False),
    ('AIS / ASN', 75, cellule('aisAsn'), 'Center', False),
]


def bande_equipements(titre_expr):
    corps = (section(titre_expr, 10)
             + aucun(27, 'Aucun équipement de bord déclaré.', '$V{nombreEquipements} == 0')
             + table(25, 'dsEquipements', '$F{equipements}', COLONNES_EQUIPEMENTS, '$V{nombreEquipements} > 0'))
    return bande(corps, 62, 'Stretch')


# ------------------------------------------------------------------ communs

def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Navire', 'Reseau'), 'name="%s"' % nom)
    if TITRE_RESEAU in s:
        s = un(s, TITRE_RESEAU, TITRE_NAVIRE, n=s.count(TITRE_RESEAU))
    return libelles_navire(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    # motifImplantation est un champ du navire (rubrique 5.1) : seul le type Implantation est interdit.
    sans_motif = s.replace('motifImplantation', '')
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsLiaisons', 'dsSites', 'RESEAU',
                     'Mmsi', 'MMSI', 'Ussd', 'USSD', 'station.', 'Implantation', 'Installateur', 'eronef', 'éronef',
                     'uuid="@"']:
        assert interdit not in sans_motif, (nom, interdit)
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


# ------------------------------------------------------------------ DechargeNavire

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeNavire', '''
  DechargeNavire : accusé de réception d'une demande d'autorisation d'exploitation d'une station
  radioélectrique à bord d'un navire (DRRRS, DemandeNavire), produit par l'événement kernel du même
  nom sur l'« Accepter » de la Numérotation. Même mise en page que DechargeReseau ; l'objet porte la
  nature de la demande, le navire (nom et immatriculation sur une ligne), le lieu d'implantation, la station, le
  trafic à écouler, le nombre d'équipements de bord déclarés et les deux postes de l'annexe
  tarifaire : frais de dossier (« par navire, 200 000 FCFA ») et redevance annuelle (700 000 FCFA,
  « payable après que l'ARCEP a jugé le dossier conforme »). Le tableau des équipements est au
  rapport technique et à l'autorisation.
  Données : le JSON du dossier (variable Flowable « data », DemandeNavireOutputDTO).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_NAVIRE + CHAMP_REDEVANCE, VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    objet = cadres(b[2])
    assert '"Frais de dossier"' in objet[5] and 'Autorisation échue' in objet[2]
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'),
                        nature_demande(objet[1]), objet[2],
                        ligne(0, 'Navire', NAVIRE, gras=True),
                        ligne(0, 'Lieu d’implantation de la station', LIEU),
                        ligne(0, 'Station', STATION),
                        ligne(0, 'Trafic à écouler', TRAFIC),
                        ligne(0, 'Équipements de bord déclarés', EQUIPEMENTS_DECLARES),
                        objet[5],
                        ligne(0, 'Redevance annuelle', REDEVANCE, gras=True,
                              print_when='$F{redevanceAnnuelle} != null')])
    objet_b = bande(corps, y)
    # Sans la rubrique 3 du Réseau (ses sites), les pièces et la confirmation remontent d'un rang.
    pieces = un(b[4], '"4. PIÈCES JOINTES AU DOSSIER"', '"3. PIÈCES JOINTES AU DOSSIER"')
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER NAVIRE N ')
    confirm = un(confirm, '"5. CONFIRMATION DE RÉCEPTION"', '"4. CONFIRMATION DE RÉCEPTION"')
    s = tete + b[0] + b[1] + objet_b + pieces + confirm + queue
    finir(s, 'DechargeNavire')


# ------------------------------------------------------------------ RapportTechniqueNavire

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueNavire', '''
  RapportTechniqueNavire : rapport technique d'une demande d'autorisation d'exploitation d'une
  station radioélectrique à bord d'un navire (DRRRS, DemandeNavire), produit par l'événement kernel
  du même nom sur « Pour Validation » de l'Étude Technique. Même mise en page que
  RapportTechniqueReseau : caractéristiques de la station (nature de la demande, navire, situation
  antérieure et autorisations déjà obtenues, lieu d'implantation et coordonnées, motif, type de
  station, bande de fréquences exploitée, trafic à écouler), équipements de bord (tableau, AIS / ASN
  compris), conclusion, visas. La conclusion et les visas forment une seule bande : ils changent de
  page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<parameter ', DS_EQUIPEMENTS)
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_NAVIRE, VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    nature = cadres(b[1])[1]
    assert '"Nature de la demande"' in nature
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA STATION"', 10),
        nature,
        ligne(0, 'Nom du navire', NOM_NAVIRE, gras=True),
        ligne(0, 'Immatriculation du navire', IMMATRICULATION),
        ligne(0, 'Navire équipé de radio auparavant', SITUATION),
        ligne(0, 'Autorisations déjà obtenues', AUTORISATIONS),
        ligne(0, 'Lieu d’implantation de la station', LIEU),
        ligne(0, 'Coordonnées', COORDONNEES),
        ligne(0, 'Motif de l’implantation', MOTIF),
        ligne(0, 'Type de station', TYPE_STATION),
        ligne(0, 'Bande de fréquences exploitée', BANDE),
        ligne(0, 'Trafic à écouler', TRAFIC),
    ], 10)
    equip_b = bande_equipements('"2. ÉQUIPEMENTS DE BORD (" + $V{nombreEquipements} + ")"')
    conclusion = un(b[4], '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"', '"3. CONCLUSION DE L’ÉTUDE TECHNIQUE"')
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER NAVIRE N ')
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = tete + b[0] + bande(caract, y) + equip_b + accoler(conclusion, signes) + queue
    finir(s, 'RapportTechniqueNavire')


# ------------------------------------------------------------------ FicheFacturationNavire

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationNavire', '''
  FicheFacturationNavire : fiche de facturation d'une demande d'autorisation d'exploitation d'une
  station radioélectrique à bord d'un navire (DRRRS, DemandeNavire), produite par l'événement kernel
  du même nom sur « Pour Validation » de l'Étude Technique. Même mise en page que
  FicheFacturationReseau.
  Données : le JSON du dossier (DemandeNavireOutputDTO) : lignesFacturation[] (designation,
  codeNature, quantite, prixUnitaire, montant), posées par le back à l'Étude et à l'Ordre de
  recette ; montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte les deux postes de l'annexe tarifaire, facturés ensemble
  (décision du 22/10/2026) : « Frais de dossier » (fraisDossier, code nature
  codeNatureFraisDossier) et « Redevance annuelle » (redevanceAnnuelle).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    # Sans lignesFacturation (le back les pose a l'Etude et a l'Ordre de recette), les deux
    # postes de l'annexe : frais de dossier et redevance annuelle.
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
      l.put("designation", "Frais de dossier");
      if ($F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
      l.put("quantite", java.math.BigDecimal.ONE);
      l.put("prixUnitaire", $F{fraisDossier});
      l.put("montant", $F{fraisDossier});
    }
    if ($F{redevanceAnnuelle} != null) {
      com.fasterxml.jackson.databind.node.ObjectNode r = a.addObject();
      r.put("designation", "Redevance annuelle");
      r.put("quantite", java.math.BigDecimal.ONE);
      r.put("prixUnitaire", $F{redevanceAnnuelle});
      r.put("montant", $F{redevanceAnnuelle});
    }
    return a.toString();''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER NAVIRE N ')
    s = avec_champs_et_variables(s, champ('nomNavire', 'nomNavire') + champ('immatriculationNavire', 'immatriculationNavire')
                                 + CHAMP_REDEVANCE, [])
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    assert '"2. OBJET DE LA FACTURATION"' in b[2]
    nature = cadres(b[2])[1]
    assert '"Nature de la demande"' in nature
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'),
                        nature,
                        ligne(0, 'Nom du navire', NOM_NAVIRE),
                        ligne(0, 'Immatriculation du navire', IMMATRICULATION)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationNavire')


# ------------------------------------------------------------------ AttestationNavire

TEXTE_JURIDIQUE = ('La présente autorisation est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise. Elle autorise l’exploitation, à bord du navire '
                   'désigné ci-dessus, des équipements radioélectriques qui y figurent, pour le trafic indiqué : toute '
                   'modification des équipements ou de leurs caractéristiques techniques doit faire l’objet d’une nouvelle '
                   'demande auprès de l’ARCEP. Le titulaire respecte les règles applicables au service mobile maritime et '
                   'règle la redevance annuelle. La présente autorisation est personnelle : elle ne peut être ni '
                   'cédée ni transférée. Elle peut être retirée par l’ARCEP si ses conditions ne sont pas respectées.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationNavire', '''
  AttestationNavire : autorisation d'exploitation d'une station radioélectrique à bord d'un navire
  (DRRRS, DemandeNavire), mise en page comme AttestationReseau (certificat d'une page), générée par
  l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé
  « 0084/AUT/NAV/ARCEP/2026 » : l'autorisation est rangée sur le dossier.
  Objet (nature de la demande, navire, lieu d'implantation, station, trafic, durée de validité) et
  équipements de bord autorisés (tableau, AIS / ASN compris). Quand la conclusion de l'étude
  technique est un avis défavorable, un bandeau rouge sous le titre signale la décision comme à ne
  pas signer.
  Le texte juridique et les signatures forment une seule bande : ils changent de page ensemble.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = retirer(s, 'subDataset', 'dsSites')
    s = inserer_avant(s, '\t<parameter ', DS_EQUIPEMENTS)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur l’autorisation.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/AUT/NAV/ARCEP/$2"')
    s = avec_champs_et_variables(s, CHAMPS_NAVIRE + champ('conclusion', 'conclusion'), VARIABLES)
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"',
               '"AUTORISATION D’EXPLOITATION DE STATION\\nRADIOÉLECTRIQUE À BORD D’UN NAVIRE"')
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
        ligne(0, 'Nom du navire', NOM_NAVIRE, gras=True),
        ligne(0, 'Immatriculation du navire', IMMATRICULATION),
        ligne(0, 'Lieu d’implantation de la station', LIEU),
        ligne(0, 'Station', STATION),
        ligne(0, 'Trafic à écouler', TRAFIC),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    # Les annexes des sites et des liaisons du Réseau cèdent la place aux équipements de bord.
    assert '"ANNEXE : SITES DU RÉSEAU"' in b[5] and 'dsLiaisons' in b[6]
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - AUTORISATION NAVIRE N " + $V{numeroAutorisation}')
    assert 'La présente autorisation' in legal and '"Fait à : "' in signes
    s = (tete + titre + b[1] + bande(objet, y)
         + bande_equipements('"3. ÉQUIPEMENTS DE BORD AUTORISÉS (" + $V{nombreEquipements} + ")"')
         + accoler(legal, signes) + queue)
    finir(s, 'AttestationNavire')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

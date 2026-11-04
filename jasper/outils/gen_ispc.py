# Génère les quatre modèles Jasper ISPC à partir des modèles Réseau de drrrs-back/jasper, par la
# même méthode que gen_ussd.py : même mise en page, mêmes en-têtes, signatures et QR ; les
# rubriques propres au réseau (nature du réseau, types, services, sites, liaisons) sont remplacées
# par celles du formulaire officiel ISPC (rubrique 6 : fonctions du point sémaphore, cases
# cumulables ; rubriques 7 à 10 : point sémaphore local ; rubriques 11 à 13 : point sémaphore
# distant) et par les champs réels de DemandeIspcOutputDTO (fonctions[], codeIspcAttribue...).
#   python gen_ispc.py            -> écrit DechargeIspc, RapportTechniqueIspc,
#                                    FicheFacturationIspc, AttestationIspc dans drrrs-back/jasper
#   python gen_ispc.py --dest D   -> les écrit dans D
import io, os, re, sys, uuid

JASPER = r'C:\Users\chyhe\Desktop\Arcep Original\DRRS\drrrs-back\jasper'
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

# Repris de ispc-vocabulaire.ts (NATURES_DEMANDE, FONCTIONS_SEMAPHORE). Les sigles SS7 restent
# tels quels, comme à l'écran.
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"STP", "STP"},
	{"SSP", "SSP"},
	{"OMC", "OMC"},
	{"RELAIS_SCCP", "Relais SCCP"},
	{"SEP", "SEP (SP sans fonction STP)"},
	{"SCP", "SCP"},
	{"LR", "LR"},
	{"ISC", "ISC"},
	{"GMSC", "GMSC"},
	{"AUTRE", "Autre"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''

# L'ordre des cases sur le formulaire (et de l'énumération FonctionSemaphore) : les fonctions
# s'impriment dans cet ordre, quel que soit l'ordre de saisie ; une valeur inconnue va en fin.
ORDRE_FONCTIONS = ['STP', 'SSP', 'OMC', 'RELAIS_SCCP', 'SEP', 'SCP', 'LR', 'ISC', 'GMSC', 'AUTRE']
assert all(('{"%s", ' % f) in LIBELLES for f in ORDRE_FONCTIONS)


def libelles_ispc(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du service ispc (repris de ispc-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données ISPC

CHAMPS_ISPC = (champ('fabricantTypeSemaphore', 'fabricantTypeSemaphore')
               + champ('adressePhysiqueSemaphore', 'adressePhysiqueSemaphore')
               + champ('dateMiseEnService', 'dateMiseEnService')
               + champ('lieuSemaphoreMpt', 'lieuSemaphoreMpt')
               + champ('semaphoreDistantNomAdresse', 'semaphoreDistantNomAdresse')
               + champ('semaphoreDistantEmplacement', 'semaphoreDistantEmplacement')
               + champ('semaphoreDistantCodeIspc', 'semaphoreDistantCodeIspc')
               + champ('codeIspcAttribue', 'codeIspcAttribue')
               + champ('fonctions', 'fonctions'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'

# Rubrique 6 : les fonctions cochées (fonctions[].fonction), sur une ligne, dans l'ordre du
# formulaire et sans doublon ; « Autre » porte sa précision (fonctions[].precisionAutre) quand elle
# est saisie. Une entrée vide, nulle ou qui n'est pas un texte est ignorée ; une valeur inconnue
# s'imprime telle quelle, en fin de liste.
V_FONCTIONS = variable('fonctionsListe', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return ""; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return ""; }}
    java.util.List<String> ordre = java.util.Arrays.asList({", ".join('"%s"' % f for f in ORDRE_FONCTIONS)});
    java.util.List<String[]> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      {JN} f = e != null && e.isObject() ? e.get("fonction") : e;
      if (f == null || !f.isTextual() || f.asText().trim().isEmpty()) {{ continue; }}
      String v = f.asText().trim();
      String libelle = String.valueOf($P{{LIBELLES}}.getOrDefault(v, v));
      {JN} p = e.isObject() ? e.get("precisionAutre") : null;
      if ("AUTRE".equals(v) && p != null && p.isValueNode() && !p.isNull() && !p.asText().trim().isEmpty()) {{
        libelle = libelle + " : " + p.asText().trim();
      }}
      boolean deja = false;
      for (String[] x : l) {{ deja = deja || x[1].equals(libelle); }}
      if (!deja) {{ l.add(new String[] {{ v, libelle }}); }}
    }}
    // un « Autre » sans précision n'ajoute rien à un « Autre : ... » précisé
    boolean precise = false;
    for (String[] x : l) {{ precise = precise || ("AUTRE".equals(x[0]) && x[1].contains(" : ")); }}
    if (precise) {{ l.removeIf(x -> "AUTRE".equals(x[0]) && !x[1].contains(" : ")); }}
    l.sort(java.util.Comparator.<String[]>comparingInt(x -> ordre.indexOf(x[0]) < 0 ? Integer.MAX_VALUE : ordre.indexOf(x[0])));
    java.util.List<String> libelles = new java.util.ArrayList<>();
    for (String[] x : l) {{ libelles.add(x[1]); }}
    return String.join(", ", libelles);
  }} catch (Exception ex) {{ return ""; }}
}}).apply($F{{fonctions}})''')

# Rubrique 9 : demandée au mois près (« mois/année ») ; le dossier la stocke en instant complet,
# ramené ici dans le fuseau de l'ARCEP avant d'en garder le mois (le front envoie minuit heure
# locale, soit la veille à 23 h en UTC). Une valeur illisible s'imprime telle quelle.
V_DATE_MES = variable('dateMiseEnServiceTexte', '''((java.util.function.Function<String, String>) t -> {
  if (t == null || t.trim().isEmpty()) { return null; }
  String s = t.trim();
  java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("MMMM yyyy", java.util.Locale.FRENCH);
  try {
    java.time.ZoneId z = java.time.ZoneId.of($P{FUSEAU_HORAIRE});
    if (s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}.*")) {
      return java.time.ZonedDateTime.parse(s, java.time.format.DateTimeFormatter.ISO_DATE_TIME.withZone(z)).withZoneSameInstant(z).format(f);
    }
    if (s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) { return java.time.LocalDate.parse(s).format(f); }
  } catch (Exception ex) { }
  return s;
}).apply($F{dateMiseEnService})''')

# Le code ISPC attribué par l'ARCEP (champ simple, saisi à l'Étude technique) : une valeur vide ou
# faite de blancs vaut « non attribué ». Rien n'est déduit d'un autre champ -- en particulier pas
# du code du point sémaphore DISTANT (semaphoreDistantCodeIspc), qui appartient à un autre réseau.
V_CODE = variable('codeIspc', '$F{codeIspcAttribue} == null || $F{codeIspcAttribue}.trim().isEmpty() ? null : $F{codeIspcAttribue}.trim()')

# Une ligne pour le tableau de la décision (même composant que les codes USSD).
V_POINT = variable('pointJson', f'''((java.util.function.Supplier<String>) () -> {{
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
    o.put("code", $V{{codeIspc}});
    o.put("fabricant", $F{{fabricantTypeSemaphore}} == null || $F{{fabricantTypeSemaphore}}.trim().isEmpty() ? null : $F{{fabricantTypeSemaphore}}.trim());
    o.put("miseEnService", $V{{dateMiseEnServiceTexte}});
    return om.createArrayNode().add(o).toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).get()''')


def texte(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


def abrege(champ_, maxi=160, coupe=125):
    """Texte libre ramené à deux lignes environ (accusé de réception) : blancs et retours à la
    ligne réduits à une espace ; au-delà de maxi caractères, coupé au dernier mot avant coupe."""
    return ('((java.util.function.Function<String, String>) t -> {\n'
            '  if (t == null || t.trim().isEmpty()) { return "—"; }\n'
            '  String s = t.trim().replaceAll("\\\\s+", " ");\n'
            f'  if (s.length() <= {maxi}) {{ return s; }}\n'
            f'  int i = s.lastIndexOf(\' \', {coupe});\n'
            f'  return s.substring(0, i > {coupe // 2} ? i : {coupe}) + " … (texte intégral au dossier)";\n'
            f'}}).apply($F{{{champ_}}})')


NATURE_DEMANDE = '''($F{natureDemande} == null ? "—" : (String) $P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande}))
+ ("RENOUVELLEMENT".equals($F{natureDemande}) && $F{referenceAutorisationAnterieure} != null && !$F{referenceAutorisationAnterieure}.trim().isEmpty() ? " (autorisation échue : " + $F{referenceAutorisationAnterieure}.trim() + ")" : "")'''
FONCTIONS = '$V{fonctionsListe} == null || $V{fonctionsListe}.isEmpty() ? "—" : $V{fonctionsListe}'
DATE_MES = '$V{dateMiseEnServiceTexte} == null ? "—" : $V{dateMiseEnServiceTexte}'
CODE = '$V{codeIspc} == null ? "—" : $V{codeIspc}'


def distant(avec_code, abreger=False):
    """Le point sémaphore distant sur une ligne : nom et adresse (rubrique 11), emplacement (12) et,
    avec_code, son code s'il est connu (13). abreger : au-delà de 160 caractères, coupé au dernier
    mot avant 125 (accusé de réception, comme abrege())."""
    code = '\n  if (p[2] != null && !p[2].trim().isEmpty()) { l.add("code ISPC : " + p[2].trim()); }' if avec_code else ''
    fin = ('\n  String s = String.join(" — ", l).replaceAll("\\\\s+", " ");'
           '\n  if (!' + str(abreger).lower() + ' || s.length() <= 160) { return s; }'
           "\n  int i = s.lastIndexOf(' ', 125);"
           '\n  return s.substring(0, i > 62 ? i : 125) + " … (texte intégral au dossier)";')
    return ('((java.util.function.Function<String[], String>) p -> {\n'
            '  java.util.List<String> l = new java.util.ArrayList<>();\n'
            '  if (p[0] != null && !p[0].trim().isEmpty()) { l.add(p[0].trim()); }\n'
            '  if (p[1] != null && !p[1].trim().isEmpty()) { l.add("emplacement : " + p[1].trim()); }'
            + code + '\n  if (l.isEmpty()) { return "—"; }' + fin + '\n'
            '}).apply(new String[] { $F{semaphoreDistantNomAdresse}, $F{semaphoreDistantEmplacement}, $F{semaphoreDistantCodeIspc} })')


# Rubriques 11 à 13 sur une ligne (décision) : nom et adresse, emplacement, code s'il est connu.
DISTANT = distant(True)

LIB_FONCTIONS = 'Nature de l’utilisation dans le réseau'
TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_ISPC = 'Demande d’un code ISPC (point sémaphore international)'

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


def _libelle(x, w, expr, separe=False):
    box = ''
    if separe:  # libellé placé après une valeur : il porte le trait vertical (comme dans gen_ussd.py)
        box = (f'{T5}<box topPadding="3" leftPadding="10" bottomPadding="3" rightPadding="4">\n'
               f'{T6}<leftPen lineWidth="1.0" lineColor="{BORD}"/>\n{T6}<bottomPen lineWidth="1.0" lineColor="{BORD}"/>\n{T5}</box>\n')
    return (f'{T4}<textField textAdjust="StretchHeight">\n'
            f'{T5}<reportElement style="Libelle" stretchType="ContainerHeight" x="{x}" y="0" width="{w}" height="16" uuid="@"/>\n'
            + box + f'{T5}<textFieldExpression><![CDATA[{expr}]]></textFieldExpression>\n'
            f'{T4}</textField>\n')


def _valeur(x, w, expr, gras=False):
    font = '<font isBold="true"/>' if gras else ''
    return (f'{T4}<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
            f'{T5}<reportElement style="Valeur" stretchType="ContainerHeight" x="{x}" y="0" width="{w}" height="16" uuid="@"/>\n'
            f'{T5}<textElement markup="none">{font}</textElement>\n'
            f'{T5}<textFieldExpression><![CDATA[{expr}]]></textFieldExpression>\n'
            f'{T4}</textField>\n')


def ligne(y, libelle, valeur, gras=False, print_when=None):
    return ligne_x(y, '"%s"' % libelle, valeur, gras, print_when)


def ligne_x(y, libelle_expr, valeur, gras=False, print_when=None):
    """Comme ligne(), avec un libellé calculé (expression Java)."""
    return _cadre(y, _libelle(0, 200, libelle_expr) + _valeur(200, 331, valeur, gras), print_when)


def ligne_paires(y, paires):
    """paires : (libellé, expression, largeur libellé, largeur valeur, gras) ; total 531 (gen_ussd.py)."""
    assert sum(p[2] + p[3] for p in paires) == 531
    x, contenu = 0, ''
    for i, (lib, expr, wl, wv, gras) in enumerate(paires):
        contenu += _libelle(x, wl, '"%s"' % lib, separe=i > 0) + _valeur(x + wl, wv, expr, gras)
        x += wl + wv
    return _cadre(y, contenu)


def bande(contenu, hauteur, split='Prevent'):
    return f'\t\t<band height="{hauteur}" splitType="{split}">\n{contenu}\t\t</band>\n'


ENTETE_BANDE = re.compile(r'\t\t<band height="(\d+)" splitType="\w+">\n')


def accoler(haut, bas):
    """Une seule bande Prevent à partir de deux : les éléments de « bas » descendent de la hauteur
    de « haut » et flottent sous elle (positionType Float), si bien que les deux blocs changent
    de page ensemble et que « bas » suit « haut » quand celui-ci s'étire."""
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
    return re.findall(r'\n\t\t\t<frame>.*?\n\t\t\t</frame>', band, re.S)


def bandes(s):
    i = s.index('<detail>') + len('<detail>')
    j = s.index('</detail>')
    corps = s[i:j]
    liste = re.findall(r'\t\t<band .*?</band>\n', corps, re.S)
    assert ''.join(liste).strip() == corps.strip(), 'découpage des bandes'
    return s[:i] + '\n', liste, '\t' + s[j:]


def table(y, ds, source_var, colonnes, print_when):
    """Tableau (même composant que les sites du Réseau et les codes USSD)."""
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



DS_POINT = sous_dataset('dsPoint', [('code', 'code', 'java.lang.String'),
                                    ('fabricant', 'fabricant', 'java.lang.String'),
                                    ('miseEnService', 'miseEnService', 'java.lang.String')])


# ------------------------------------------------------------------ bandes ISPC communes

def lignes_local(lieu):
    """Rubriques 7 à 10 du formulaire : le point sémaphore local. lieu : expression du lieu MPT en
    projet (abrégée sur l'accusé de réception, entière ailleurs)."""
    return [ligne(0, 'Fabricant / type de point sémaphore', texte('fabricantTypeSemaphore'), gras=True),
            ligne(0, 'Adresse physique du point sémaphore', texte('adressePhysiqueSemaphore')),
            ligne(0, 'Date de mise en service (mois/année)', DATE_MES),
            ligne(0, 'Lieu(x) sémaphore(s) MPT en projet', lieu)]


def lignes_distant():
    """Rubriques 11 à 13 du formulaire : le point sémaphore distant."""
    return [ligne(0, 'Nom et adresse du point sémaphore distant', texte('semaphoreDistantNomAdresse')),
            ligne(0, 'Emplacement du point sémaphore distant', texte('semaphoreDistantEmplacement')),
            ligne(0, 'Code ISPC du point sémaphore distant', texte('semaphoreDistantCodeIspc'))]


def lignes_point_compact():
    """Rubriques 7 à 13 en quatre lignes, pour l'accusé de réception qui doit tenir sur une page
    avec le QR code (comme celui du Réseau, seule la liste des pièces l'allonge) : le fabricant et
    la date de mise en service partagent une ligne, le point distant (nom, adresse, emplacement,
    code) tient sur une autre ; les textes libres sont abrégés."""
    return [ligne_paires(0, [('Fabricant / type de point sémaphore', abrege('fabricantTypeSemaphore', 90, 70), 200, 175, True),
                             ('Mise en service', DATE_MES, 80, 76, False)]),
            ligne(0, 'Adresse physique du point sémaphore', abrege('adressePhysiqueSemaphore')),
            ligne(0, 'Lieu(x) sémaphore(s) MPT en projet', abrege('lieuSemaphoreMpt')),
            ligne(0, 'Point sémaphore distant', distant(True, abreger=True))]


def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Ispc', 'Reseau'), 'name="%s"' % nom)
    s = un(s, TITRE_RESEAU, TITRE_ISPC, n=s.count(TITRE_RESEAU))
    return libelles_ispc(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsSites', 'dsLiaisons', 'RESEAU',
                     'Ussd', 'USSD', 'ussd', 'Mmsi', 'MMSI', 'mmsi', 'uuid="@"']:
        assert interdit not in s, (nom, interdit)
    # Hors du commentaire d'en-tête (qui nomme le modèle Réseau d'origine) et du libellé officiel de
    # la rubrique 6 (« nature de l'utilisation dans le réseau »), plus aucun « réseau ».
    corps = re.sub(r'<!--.*?-->', '', s, count=1, flags=re.S).replace(LIB_FONCTIONS, '')
    reste = [m.group(0) for m in re.finditer(r'(?i)r[ée]seau', corps)]
    assert not reste, (nom, reste)
    assert '--' not in re.search(r'<!--(.*?)-->', s, re.S).group(1), (nom, 'double tiret dans le commentaire XML')
    cible = os.path.join(DEST, nom + '.jrxml')
    io.open(cible, 'w', encoding='utf-8', newline='\n').write(s)
    print(nom, '->', cible, len(s), 'caractères')


def champs_reseau_hors(s, *noms):
    for n in noms:
        s = retirer(s, 'field', n)
    return s


def avec_champs_et_variables(s, variables):
    s = inserer_avant(s, '\t<variable ', CHAMPS_ISPC)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargeIspc

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeIspc', '''
  DechargeIspc : accusé de réception d'une demande de code de point sémaphore international (ISPC)
  (DRRRS, DemandeIspc), produit par l'événement kernel du même nom sur l'« Accepter » de la
  Numérotation. Même mise en page que DechargeReseau ; la rubrique 3 reprend les rubriques 6 à 13
  du formulaire officiel ISPC : fonctions du point sémaphore, point sémaphore local, point
  sémaphore distant.
  Données : le JSON du dossier (variable Flowable « data », DemandeIspcOutputDTO).
  L'adresse physique, le lieu sémaphore MPT en projet et le point distant (nom, adresse,
  emplacement), textes libres, sont abrégés à deux lignes environ (« … (texte intégral au
  dossier) ») : seule la liste des pièces reçues allonge alors la page, comme pour le Réseau.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    # natureActivite (client.natureActivite) reste : la ligne « Nature d'activité » de la rubrique 1.
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_FONCTIONS, V_DATE_MES])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    assert '"Nature d\'activité"' in b[1]
    # 2. objet : nature de la demande (cases), autorisation échue (renouvellement), frais.
    objet = cadres(b[2])
    nature_dem = un(un(objet[1], 'Nouveau réseau', 'Nouvelle demande'), 'x="224" y="0" width="70"', 'x="224" y="0" width="76"')
    renouv, frais = objet[2], objet[5]
    assert '"Autorisation échue (renouvellement)"' in renouv and '"Frais de dossier"' in frais
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'), nature_dem.lstrip('\n') + '\n', renouv.lstrip('\n') + '\n',
                        frais.lstrip('\n') + '\n'])
    objet_b = bande(corps, y)
    # 3. le point sémaphore (rubriques 6 à 13 du formulaire), à la place des sites du réseau.
    corps, y = empiler([section('"3. POINT SÉMAPHORE CONCERNÉ"'), ligne(0, LIB_FONCTIONS, FONCTIONS, gras=True)]
                       + lignes_point_compact())
    point_b = bande(corps, y, split='Stretch')
    assert '"4. PIÈCES JOINTES AU DOSSIER"' in b[4]
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER ISPC N ')
    s = tete + b[0] + b[1] + objet_b + point_b + b[4] + confirm + queue
    finir(s, 'DechargeIspc')


# ------------------------------------------------------------------ RapportTechniqueIspc

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueIspc', '''
  RapportTechniqueIspc : rapport technique d'une demande de code ISPC (DRRRS, DemandeIspc), produit
  par l'événement kernel du même nom sur « Pour Validation » de l'Étude Technique. Même mise en
  page que RapportTechniqueReseau : caractéristiques de la demande (nature, fonctions du point
  sémaphore), point sémaphore local, point sémaphore distant et code ISPC attribué par l'ARCEP
  (codeIspcAttribue, saisi à l'Étude technique), conclusion, visas. La conclusion et les visas
  forment une seule bande : ils changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_FONCTIONS, V_DATE_MES, V_CODE])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DEMANDE"', 10),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, LIB_FONCTIONS, FONCTIONS, gras=True),
    ], 10)
    local, yl = empiler([section('"2. POINT SÉMAPHORE LOCAL"', 10)] + lignes_local(texte('lieuSemaphoreMpt')), 10)
    # Le code attribué sous le code du point distant, comme le code sollicité et le code attribué
    # de l'USSD : « — » tant que l'ARCEP n'a rien saisi.
    distant, yd = empiler([section('"3. POINT SÉMAPHORE DISTANT ET CODE ISPC ATTRIBUÉ"', 10)]
                          + lignes_distant()
                          + [ligne(0, 'Code ISPC attribué par l’ARCEP', CODE, gras=True)], 10)
    assert '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"' in b[4]
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER ISPC N ')
    # La partie de longueur variable (lieux, adresses) précède la conclusion : celle-ci et les
    # visas forment une seule bande Prevent, pour que les visas ne partent jamais seuls.
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = (tete + b[0] + bande(caract, y) + bande(local, yl, 'Stretch') + bande(distant, yd, 'Stretch')
         + accoler(b[4], signes) + queue)
    finir(s, 'RapportTechniqueIspc')


# ------------------------------------------------------------------ FicheFacturationIspc

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationIspc', '''
  FicheFacturationIspc : fiche de facturation d'une demande de code ISPC (DRRRS, DemandeIspc),
  produite par l'événement kernel du même nom sur « Pour Validation » d'« Établir l'Ordre de
  Recette ». Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeIspcOutputDTO), complété au besoin par le front :
    lignesFacturation[] (designation, codeNature, quantite, prixUnitaire, montant),
    montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte une ligne unique : « Frais de dossier — attribution de
  code ISPC » au montant de fraisDossier (code nature : codeNatureFraisDossier).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           '''    l.put("designation", "Frais de dossier — attribution de code ISPC");''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER ISPC N ')
    s = inserer_avant(s, '\t<variable ', CHAMPS_ISPC)
    s = inserer_avant(s, '\t<variable name="lignesJson"', V_FONCTIONS + V_CODE)
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    objet = cadres(b[2])
    assert '"Nature de la demande"' in objet[1]
    nature_dem = objet[1]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'), nature_dem.lstrip('\n') + '\n',
                        ligne(0, LIB_FONCTIONS, FONCTIONS),
                        ligne(0, 'Fabricant / type de point sémaphore', texte('fabricantTypeSemaphore')),
                        ligne(0, 'Code ISPC attribué', CODE)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationIspc')


# ------------------------------------------------------------------ AttestationIspc

TEXTE_JURIDIQUE = ('La présente décision est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise, du plan national de numérotation et de la '
                   'Recommandation UIT-T Q.708 (attribution des codes de points sémaphores internationaux). Le code ISPC '
                   'attribué est propre au point sémaphore désigné ci-dessus : il ne peut être ni cédé ni utilisé pour un '
                   'autre point sémaphore. Toute modification des fonctions, du matériel ou de l’emplacement du point '
                   'sémaphore, ainsi que sa mise hors service définitive, doit être déclarée à l’ARCEP. Un code non '
                   'exploité conformément à la présente décision peut être retiré par l’ARCEP.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationIspc', '''
  AttestationIspc : décision d'attribution de code ISPC (DRRRS, DemandeIspc), mise en page comme
  AttestationReseau (certificat d'une page), générée par l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé « 0084/ATT/ISPC/ARCEP/2026 ».
  Code ISPC attribué : codeIspcAttribue (champ simple du dossier, saisi à l'Étude technique), rien
  d'autre, et jamais le code du point sémaphore distant. Sans code attribué, la rubrique 3 le dit et
  un bandeau rouge sous le titre signale la décision comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : quand le dossier est long, ils
  passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_POINT)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur la décision.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/ATT/ISPC/ARCEP/$2"')
    s = avec_champs_et_variables(s, [V_FONCTIONS, V_DATE_MES, V_CODE, V_POINT])
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"', '"DÉCISION D’ATTRIBUTION\\nDE CODE ISPC"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») sert ici à signaler une
    # décision sans code attribué ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})', '$V{codeIspc} == null')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"Aucun code ISPC attribué n’est saisi sur le dossier : décision à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE LA DÉCISION"'),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, LIB_FONCTIONS, FONCTIONS, gras=True),
        ligne(0, 'Adresse physique du point sémaphore', texte('adressePhysiqueSemaphore')),
        ligne(0, 'Point sémaphore distant', DISTANT),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    code = (section('"3. CODE ISPC ATTRIBUÉ"')
            + aucun(25, 'Aucun code ISPC attribué n’est renseigné sur le dossier.', '$V{codeIspc} == null')
            + table(23, 'dsPoint', '$V{pointJson}', [
                ('Code ISPC attribué', 177, '$F{code} != null ? $F{code} : "—"', 'Center', True),
                ('Fabricant / type de point sémaphore', 177, '$F{fabricant} != null ? $F{fabricant} : "—"', 'Center', False),
                ('Mise en service (mois/année)', 177, '$F{miseEnService} != null ? $F{miseEnService} : "—"', 'Center', False),
            ], '$V{codeIspc} != null'))
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - ATTRIBUTION CODE ISPC N " + $V{numeroAutorisation} + ($V{codeIspc} != null ? " - ISPC " + $V{codeIspc} : "")')
    # L'objet et le code, de longueur variable, précèdent le texte juridique (qui renvoie au « point
    # sémaphore désigné ci-dessus ») : texte et signatures forment une seule bande Prevent, pour
    # que les signatures ne partent jamais seules en page 2. Les annexes du Réseau (sites,
    # liaisons) disparaissent.
    assert 'La présente décision' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y) + bande(code, 59, 'Stretch') + accoler(legal, signes) + queue
    finir(s, 'AttestationIspc')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

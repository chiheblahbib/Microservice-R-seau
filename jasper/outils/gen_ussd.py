# Génère les quatre modèles Jasper USSD à partir des modèles Réseau de drrrs-back/jasper :
# même mise en page, mêmes en-têtes, signatures et QR ; les rubriques propres au réseau
# (nature du réseau, types, services, sites, liaisons) sont remplacées par celles du
# formulaire officiel USSD (rubriques 3 à 7).
#   python gen_ussd.py            -> écrit DechargeUssd, RapportTechniqueUssd,
#                                    FicheFacturationUssd, AttestationUssd dans drrrs-back/jasper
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

LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"TELEPHONIE_MOBILE", "Réseau de téléphonie mobile"},
	{"TELEPHONIE_FIXE", "Réseau de téléphonie fixe"},
	{"SERVICE_VALEUR_AJOUTEE", "Service à valeur ajoutée"},
	{"AUTRE", "Autre réseau ou service"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_ussd(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du service ussd (repris de ussd-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données USSD

CHAMPS_USSD = (champ('natureActivite', 'natureActivite')
               + champ('natureActivitePrecision', 'natureActivitePrecision')
               + champ('codesAttribues', 'codesAttribues', 'java.lang.Integer')
               + champ('codesEnUtilisation', 'codesEnUtilisation', 'java.lang.Integer')
               + champ('tauxUtilisation', 'tauxUtilisation', 'java.math.BigDecimal')
               + champ('nombreCodesSollicites', 'nombreCodesSollicites', 'java.lang.Integer')
               + champ('formatCodes', 'formatCodes')
               + champ('descriptionServices', 'descriptionServices')
               + champ('tarifUsagers', 'tarifUsagers')
               + champ('codes', 'codes'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'

V_NATURE_ACTIVITE = variable('natureActiviteLibelle', '''$F{natureActivite} == null || $F{natureActivite}.trim().isEmpty() ? null
: "AUTRE".equals($F{natureActivite}) && $F{natureActivitePrecision} != null && !$F{natureActivitePrecision}.trim().isEmpty()
  ? "Autre : " + $F{natureActivitePrecision}.trim()
  : String.valueOf($P{LIBELLES}.getOrDefault($F{natureActivite}, $F{natureActivite}))''')

# Les codes saisis, dans l'ordre de préférence (rang croissant, sans rang à la fin) ;
# une ligne sans code est ignorée. Chaque ligne est normalisée pour les sous-datasets typés :
# code et codeAttribue en texte, rang en entier (un rang illisible, « abc », est retiré).
# avec_format : le format donné code par code (codes[].format) est gardé aussi -- le rapport et
# la décision l'impriment ; la décharge et la fiche, déjà déployées, gardent la variable d'origine.
def v_codes_tries(avec_format=False):
    format_ = (f'''
        {JN} f = e.get("format");
        if (f != null && f.isValueNode() && !f.isNull() && !f.asText().trim().isEmpty()) {{ o.put("format", f.asText().trim()); }}''' if avec_format else '')
    return variable('codesTries', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return "[]"; }}
  try {{
    {OM} om = new {OM}();
    {JN} n = om.readTree(t);
    if (n == null || !n.isArray()) {{ return "[]"; }}
    java.util.List<{JN}> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      if (e != null && e.isObject() && e.get("code") != null && !e.get("code").isNull()
          && !e.get("code").asText().trim().isEmpty()) {{
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("code", e.get("code").asText().trim());
        {JN} r = e.get("rang");
        int rang = r != null && (r.isNumber() || r.isTextual()) ? r.asInt(Integer.MIN_VALUE) : Integer.MIN_VALUE;
        if (rang != Integer.MIN_VALUE) {{ o.put("rang", rang); }}
        {JN} c = e.get("codeAttribue");
        if (c != null && c.isValueNode() && !c.isNull() && !c.asText().trim().isEmpty()) {{ o.put("codeAttribue", c.asText().trim()); }}{format_}
        l.add(o);
      }}
    }}
    l.sort(java.util.Comparator.<{JN}>comparingInt(e -> e.get("rang") != null && !e.get("rang").isNull()
        ? e.get("rang").asInt(Integer.MAX_VALUE) : Integer.MAX_VALUE));
    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    for ({JN} e : l) {{ a.add(e); }}
    return a.toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).apply($F{{codes}})''')


V_CODES_TRIES = v_codes_tries()
V_CODES_TRIES_FORMAT = v_codes_tries(avec_format=True)

# Le tableau « Codes USSD à attribuer » saisi à l'Étude technique (DemandeUssd.attributions).
CHAMP_ATTRIBUTIONS = champ('attributions', 'attributions')

V_NOMBRE_CODES = variable('nombreCodes', f'''((java.util.function.Function<String, Integer>) t -> {{
  try {{ return new {OM}().readTree(t).size(); }} catch (Exception ex) {{ return 0; }}
}}).apply($V{{codesTries}})''', 'java.lang.Integer')

# « 1) *123#     2) *124# » : les codes par préférence, sur une ligne.
V_CODES_LISTE = variable('codesListe', f'''((java.util.function.Function<String, String>) t -> {{
  try {{
    java.util.List<String> l = new java.util.ArrayList<>();
    int i = 0;
    for ({JN} e : new {OM}().readTree(t)) {{
      i++;
      int rang = e.get("rang") != null && !e.get("rang").isNull() ? e.get("rang").asInt(i) : i;
      l.add(rang + ")  " + e.get("code").asText().trim());
    }}
    return String.join("      ", l);
  }} catch (Exception ex) {{ return ""; }}
}}).apply($V{{codesTries}})''')

# Les codes que l'ARCEP attribue, avec leur format : le tableau « Codes USSD à attribuer » saisi
# par le technicien à l'Étude technique (attributions[], dans l'ordre du tableau). Un dossier
# antérieur, qui n'a que le code attribué ligne à ligne, est lu dans codes[].codeAttribue (format
# de la ligne). Aucun code n'est déduit des codes demandés : sans code attribué, le rapport et la
# décision le disent. Suppose $V{codesTries} calculé avec le format (V_CODES_TRIES_FORMAT).
V_CODES_ATTRIBUES = variable('codesAttribuesJson', f'''((java.util.function.BiFunction<String, String, String>) (attributions, codes) -> {{
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    {JN} n = attributions == null || attributions.trim().isEmpty() ? null : om.readTree(attributions);
    if (n != null && n.isArray()) {{
      java.util.List<{JN}> l = new java.util.ArrayList<>();
      for ({JN} e : n) {{
        if (e != null && e.isObject() && e.get("code") != null && !e.get("code").isNull()
            && !e.get("code").asText().trim().isEmpty()) {{ l.add(e); }}
      }}
      l.sort(java.util.Comparator.<{JN}>comparingInt(e -> e.get("rang") != null && (e.get("rang").isNumber() || e.get("rang").isTextual())
          ? e.get("rang").asInt(Integer.MAX_VALUE) : Integer.MAX_VALUE));
      for ({JN} e : l) {{
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("code", e.get("code").asText().trim());
        {JN} f = e.get("format");
        if (f != null && f.isValueNode() && !f.isNull() && !f.asText().trim().isEmpty()) {{ o.put("format", f.asText().trim()); }}
        a.add(o);
      }}
    }}
    if (a.size() == 0) {{
      for ({JN} e : om.readTree(codes)) {{
        {JN} c = e.get("codeAttribue");
        if (c == null || c.isNull() || c.asText().trim().isEmpty()) {{ continue; }}
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("code", c.asText().trim());
        if (e.get("format") != null) {{ o.put("format", e.get("format").asText()); }}
        a.add(o);
      }}
    }}
    return a.toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).apply($F{{attributions}}, $V{{codesTries}})''')

V_NOMBRE_ATTRIBUES = variable('nombreAttribues', f'''((java.util.function.Function<String, Integer>) t -> {{
  try {{ return new {OM}().readTree(t).size(); }} catch (Exception ex) {{ return 0; }}
}}).apply($V{{codesAttribuesJson}})''', 'java.lang.Integer')


def texte(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


def entier(champ_):
    return f'$F{{{champ_}}} == null ? "—" : String.valueOf($F{{{champ_}}})'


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


TAUX = ('$F{tauxUtilisation} == null ? "—" : new java.text.DecimalFormat("0.##", '
        'java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE)).format($F{tauxUtilisation}) + " %"')
NATURE_ACTIVITE = '$V{natureActiviteLibelle} == null ? "—" : $V{natureActiviteLibelle}'
NATURE_DEMANDE = '''($F{natureDemande} == null ? "—" : (String) $P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande}))
+ ("RENOUVELLEMENT".equals($F{natureDemande}) && $F{referenceAutorisationAnterieure} != null && !$F{referenceAutorisationAnterieure}.trim().isEmpty() ? " (autorisation échue : " + $F{referenceAutorisationAnterieure}.trim() + ")" : "")'''
NOMBRE_SOLLICITES = '$F{nombreCodesSollicites} != null ? String.valueOf($F{nombreCodesSollicites}) : ($V{nombreCodes} > 0 ? String.valueOf($V{nombreCodes}) : "—")'
CODES_LISTE = '$V{codesListe} == null || $V{codesListe}.isEmpty() ? "—" : $V{codesListe}'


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
    if separe:  # libellé placé après une valeur : il porte le trait vertical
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
    return _cadre(y, _libelle(0, 200, '"%s"' % libelle) + _valeur(200, 331, valeur, gras), print_when)


def ligne_paires(y, paires):
    """paires : (libellé, expression, largeur libellé, largeur valeur) ; total 531."""
    assert sum(p[2] + p[3] for p in paires) == 531
    x, contenu = 0, ''
    for i, (lib, expr, wl, wv) in enumerate(paires):
        contenu += _libelle(x, wl, '"%s"' % lib, separe=i > 0) + _valeur(x + wl, wv, expr, gras=True)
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


def table_codes(y, ds, source_var, colonnes, print_when):
    """Tableau des codes (même composant que les sites du Réseau)."""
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


# ------------------------------------------------------------------ bandes USSD communes

def lignes_bilan():
    """Rubrique 4 (bilan de l'existant) puis nombre et format sollicités : deux lignes de paires
    aux mêmes colonnes (libellés de 130, valeurs de 47), pour que les valeurs s'alignent.
    codesAttribues est le nombre de codes que l'opérateur DÉTIENT déjà (« Codes déjà attribués »
    à l'écran), à ne pas confondre avec les codes attribués par ce dossier."""
    return [ligne_paires(0, [('Codes USSD déjà attribués', entier('codesAttribues'), 130, 47),
                             ('En cours d’utilisation', entier('codesEnUtilisation'), 130, 47),
                             ('Taux d’utilisation', TAUX, 130, 47)]),
            ligne_paires(0, [('Nombre de codes sollicités', NOMBRE_SOLLICITES, 130, 47),
                             ('Format des codes sollicités', texte('formatCodes'), 130, 224)])]


def bande_bilan_et_codes(numero, y0=8):
    """Rubriques 4 et 5 : bilan de l'existant, nombre et format, codes par préférence."""
    corps, y = empiler([section(f'"{numero}. RENSEIGNEMENTS TECHNIQUES ET CODES SOLLICITÉS"', y0)]
                       + lignes_bilan()
                       + [ligne(0, 'Code(s) USSD sollicité(s) par préférence', CODES_LISTE, gras=True)], y0)
    return bande(corps, y)


def bande_services(numero, y0=8):
    """Rubriques 6 et 7 : description des services offerts, tarif appliqué aux usagers."""
    corps, y = empiler([
        section(f'"{numero}. SERVICES OFFERTS SUR LE(S) CODE(S) USSD"', y0),
        ligne(0, 'Description du ou des services offerts', texte('descriptionServices')),
        ligne(0, 'Tarif appliqué aux usagers', texte('tarifUsagers')),
    ], y0)
    return bande(corps, y, split='Stretch')


def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Ussd', 'Reseau'), 'name="%s"' % nom)
    s = un(s, 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques',
           'Demande d’attribution de codes USSD', n=s.count('Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'))
    return libelles_ussd(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsSites', 'dsLiaisons', 'RESEAU']:
        assert interdit not in s, (nom, interdit)
    cible = os.path.join(DEST, nom + '.jrxml')
    io.open(cible, 'w', encoding='utf-8', newline='\n').write(s)
    print(nom, '->', cible, len(s), 'caractères')


def champs_reseau_hors(s, *noms):
    for n in noms:
        s = retirer(s, 'field', n)
    return s


def avec_champs_et_variables(s, variables, champs_en_plus=''):
    s = inserer_avant(s, '\t<variable ', CHAMPS_USSD + champs_en_plus)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargeUssd

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeUssd', '''
  DechargeUssd : accusé de réception d'une demande d'attribution de codes USSD (DRRRS, DemandeUssd),
  produit par l'événement kernel du même nom sur l'« Accepter » de la Numérotation. Même mise en
  page que DechargeReseau ; les rubriques sont celles du formulaire officiel USSD (3 à 7).
  Données : le JSON du dossier (variable Flowable « data », DemandeUssdOutputDTO).
  Les services offerts et le tarif, textes libres sans limite, sont abrégés à deux lignes environ
  (« … (texte intégral au dossier) ») : seule la liste des pièces reçues allonge alors la page,
  comme pour le Réseau, et la rubrique 5 passe entière en page 2 avec le QR code.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_CODES_TRIES, V_NOMBRE_CODES, V_CODES_LISTE])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    # 1. identification : la nature d'activité passe dans l'objet de la demande (rubrique 3)
    ident = b[1]
    f = [c for c in cadres(ident) if '"Nature d\'activité"' in c]
    assert len(f) == 1
    ident = un(ident.replace(f[0], ''), '<band height="167"', '<band height="151"')
    # 2. objet : nature de la demande (cases), renouvellement, nature de l'activité, services
    # offerts et tarif (rubriques 6 et 7, à la place des types et services du réseau), frais.
    # Cinq rubriques comme le Réseau : un dossier courant tient sur une page, QR compris. Les
    # textes libres (services, tarif) sont abrégés : l'accusé de réception n'en reprend que le début.
    objet = cadres(b[2])
    nature_dem = un(un(objet[1], 'Nouveau réseau', 'Nouvelle demande'), 'x="224" y="0" width="70"', 'x="224" y="0" width="76"')
    renouv, frais = objet[2], objet[5]
    assert '"Autorisation échue (renouvellement)"' in renouv and '"Frais de dossier"' in frais
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'), nature_dem.lstrip('\n') + '\n', renouv.lstrip('\n') + '\n',
                        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
                        ligne(0, 'Service(s) offert(s) sur le(s) code(s)', abrege('descriptionServices')),
                        ligne(0, 'Tarif appliqué aux usagers', abrege('tarifUsagers')),
                        frais.lstrip('\n') + '\n'])
    objet_b = bande(corps, y, split='Stretch')
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER USSD N ')
    s = tete + b[0] + ident + objet_b + bande_bilan_et_codes(3) + b[4] + confirm + queue
    finir(s, 'DechargeUssd')


# ------------------------------------------------------------------ RapportTechniqueUssd

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueUssd', '''
  RapportTechniqueUssd : rapport technique d'une demande d'attribution de codes USSD (DRRRS,
  DemandeUssd), produit par l'événement kernel du même nom sur « Pour Validation » de l'Étude
  Technique. Même mise en page que RapportTechniqueReseau : caractéristiques de la demande, codes
  sollicités (format et code, par préférence), codes à attribuer saisis par le technicien
  (attributions[] ; pour un dossier antérieur, codes[].codeAttribue), services et tarif,
  conclusion, visas. La conclusion et les visas forment une seule bande : ils changent de page
  ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', sous_dataset('dsCodes', [('rang', 'rang', 'java.lang.Integer'),
                                                                     ('format', 'format', 'java.lang.String'),
                                                                     ('code', 'code', 'java.lang.String')])
                      + sous_dataset('dsAttributions', [('format', 'format', 'java.lang.String'),
                                                        ('code', 'code', 'java.lang.String')]))
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_CODES_TRIES_FORMAT, V_NOMBRE_CODES, V_CODES_LISTE,
                                     V_CODES_ATTRIBUES, V_NOMBRE_ATTRIBUES], CHAMP_ATTRIBUTIONS)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DEMANDE"', 10),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
    ] + lignes_bilan(), 10)
    format_ = '$F{format} != null && !$F{format}.trim().isEmpty() ? $F{format}.trim() : "—"'
    codes = (section('"2. CODES USSD SOLLICITÉS (" + $V{nombreCodes} + ")"', 10)
             + aucun(27, 'Aucun code saisi.', '$V{nombreCodes} == 0')
             + table_codes(25, 'dsCodes', '$V{codesTries}', [
                 ('Rang de préférence', 110, '$F{rang} != null ? String.valueOf($F{rang}) : String.valueOf($V{REPORT_COUNT})', 'Center', False),
                 ('Format du code USSD sollicité', 210, format_, 'Center', False),
                 ('Code USSD sollicité', 211, '$F{code} != null ? $F{code} : "—"', 'Center', True),
             ], '$V{nombreCodes} > 0'))
    a_attribuer = (section('"3. CODES USSD À ATTRIBUER (" + $V{nombreAttribues} + ")"', 10)
                   + aucun(27, 'Aucun code à attribuer n’est saisi.', '$V{nombreAttribues} == 0')
                   + table_codes(25, 'dsAttributions', '$V{codesAttribuesJson}', [
                       ('N°', 110, '$V{REPORT_COUNT}', 'Center', False),
                       ('Format du code USSD', 210, format_, 'Center', False),
                       ('Code USSD à attribuer', 211, '$F{code} != null ? $F{code} : "—"', 'Center', True),
                   ], '$V{nombreAttribues} > 0'))
    services = bande_services(4, 10)
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER USSD N ')
    # La partie de longueur variable (codes, services, tarif) précède la conclusion : celle-ci et
    # les visas forment une seule bande Prevent, pour que les visas ne partent jamais seuls.
    assert 'DOSSIER TRAITÉ PAR' in signes
    conclusion = un(b[4], '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"', '"5. CONCLUSION DE L’ÉTUDE TECHNIQUE"')
    s = (tete + b[0] + bande(caract, y) + bande(codes, 62, 'Stretch') + bande(a_attribuer, 62, 'Stretch')
         + services + accoler(conclusion, signes) + queue)
    finir(s, 'RapportTechniqueUssd')


# ------------------------------------------------------------------ FicheFacturationUssd

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationUssd', '''
  FicheFacturationUssd : fiche de facturation d'une demande d'attribution de codes USSD (DRRRS,
  DemandeUssd), produite par l'événement kernel du même nom sur « Pour Validation » d'« Établir
  l'Ordre de Recette ». Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeUssdOutputDTO), complété au besoin par le front :
    lignesFacturation[] (designation, codeNature, quantite, prixUnitaire, montant),
    montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte une ligne unique : « Frais de dossier — attribution de
  codes USSD » au montant de fraisDossier (code nature : codeNatureFraisDossier).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           '''    l.put("designation", "Frais de dossier — attribution de codes USSD");''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER USSD N ')
    # les variables USSD avant lignesJson (ordre d'évaluation)
    s = inserer_avant(s, '\t<variable ', CHAMPS_USSD)
    s = inserer_avant(s, '\t<variable name="lignesJson"', V_NATURE_ACTIVITE + V_CODES_TRIES + V_NOMBRE_CODES + V_CODES_LISTE)
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    objet = cadres(b[2])
    assert '"Nature de la demande"' in objet[1]
    nature_dem = objet[1]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'), nature_dem.lstrip('\n') + '\n',
                        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE),
                        ligne(0, 'Code(s) USSD sollicité(s)', CODES_LISTE),
                        ligne(0, 'Nombre de codes sollicités', NOMBRE_SOLLICITES)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationUssd')


# ------------------------------------------------------------------ AttestationUssd

def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationUssd', '''
  AttestationUssd : décision d'attribution de codes USSD (DRRRS, DemandeUssd), mise en page comme
  AttestationReseau (certificat d'une page), générée par l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé « 0084/ATT/USSD/ARCEP/2026 ».
  Codes attribués : le tableau « Codes USSD à attribuer » saisi par le technicien à l'Étude
  technique (attributions[] : format et code) ; pour un dossier antérieur, les codes[].codeAttribue
  renseignés. Les mêmes que sur le rapport technique. Sans aucun code attribué, la rubrique 3 porte
  « Aucun code attribué » et un bandeau rouge sous le titre signale la décision comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : quand les services et le tarif
  sont longs, ils passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', sous_dataset('dsAttribues', [('format', 'format', 'java.lang.String'),
                                                                         ('code', 'code', 'java.lang.String')]))
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur la décision.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/ATT/USSD/ARCEP/$2"')
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_CODES_TRIES_FORMAT, V_NOMBRE_CODES, V_CODES_ATTRIBUES,
                                     V_NOMBRE_ATTRIBUES], CHAMP_ATTRIBUTIONS)
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"', '"DÉCISION D’ATTRIBUTION\\nDE CODES USSD"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») sert ici à signaler une
    # décision sans code attribué ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})', '$V{nombreAttribues} == 0')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"Aucun code attribué n’est saisi sur le dossier : décision à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE LA DÉCISION"'),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
        ligne(0, 'Code(s) USSD attribué(s)', '$V{nombreAttribues} == 0 ? "Aucun code attribué" : $V{nombreAttribues} + " code(s), détaillé(s) ci-dessous"'),
        ligne(0, 'Service(s) offert(s) sur le(s) code(s)', texte('descriptionServices')),
        ligne(0, 'Tarif appliqué aux usagers', texte('tarifUsagers')),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    codes = (section('"3. CODES USSD ATTRIBUÉS"')
             + aucun(25, 'Aucun code attribué n’est renseigné sur le dossier.', '$V{nombreAttribues} == 0')
             + table_codes(23, 'dsAttribues', '$V{codesAttribuesJson}', [
                 ('N°', 40, '$V{REPORT_COUNT}', 'Center', False),
                 ('Format du code USSD', 245, '$F{format} != null && !$F{format}.trim().isEmpty() ? $F{format}.trim() : "—"', 'Center', False),
                 ('Code USSD attribué', 246, '$F{code} != null ? $F{code} : "—"', 'Center', True),
             ], '$V{nombreAttribues} > 0'))
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["La présente décision est délivrée en application de la loi n°026/2018 portant réglementation des communications électroniques en République gabonaise et du plan national de numérotation. Les codes attribués sont personnels et ne peuvent être cédés. Ils sont exploités pour les seuls services décrits ci-dessus ; toute modification de ces services ou des tarifs appliqués aux usagers requiert l’avis préalable de l’ARCEP. Un code non exploité peut être retiré par l’ARCEP."]]></textFieldExpression>')
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N "', '"ARCEP - ATTRIBUTION CODES USSD N "')
    # Services, tarif et codes, de longueur variable, précèdent le texte juridique (qui renvoie aux
    # « services décrits ci-dessus ») : texte et signatures forment une seule bande Prevent, pour que
    # les signatures ne partent jamais seules en page 2.
    assert 'La présente décision' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y) + bande(codes, 59, 'Stretch') + accoler(legal, signes) + queue
    finir(s, 'AttestationUssd')


if __name__ == '__main__':
    decharge()
    rapport()
    fiche()
    attestation()

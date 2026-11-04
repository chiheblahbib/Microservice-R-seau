# Génère les quatre modèles Jasper PQ (bloc de numéros) à partir des modèles Réseau de
# drrrs-back/jasper, par la méthode de gen_ussd.py : même mise en page, mêmes en-têtes,
# signatures et QR ; les rubriques propres au réseau (nature du réseau, types, services, sites,
# liaisons) sont remplacées par celles du formulaire officiel PQ (rubriques 3 et 4) et par les
# champs de DemandePqOutputDTO (natureActivite, typeOperation, etatUtilisationBlocs, blocs[]).
#   python gen_pq.py              -> écrit DechargePq, RapportTechniquePq, FicheFacturationPq,
#                                    AttestationPq dans drrrs-back/jasper
#   python gen_pq.py --dest <dossier>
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

# Repris de pq-vocabulaire.ts côté front (NATURES_DEMANDE, NATURES_ACTIVITE, TYPES_OPERATION).
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"TELEPHONIE_MOBILE", "Réseau de téléphonie mobile"},
	{"TELEPHONIE_FIXE", "Réseau de téléphonie fixe"},
	{"ATTRIBUTION", "Demande d’attribution"},
	{"RESTITUTION", "Restitution"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_pq(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du service pq (repris de pq-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données PQ

CHAMPS_PQ = (champ('natureActivite', 'natureActivite')
             + champ('typeOperation', 'typeOperation')
             + champ('etatUtilisationBlocs', 'etatUtilisationBlocs')
             + champ('blocs', 'blocs'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'

V_NATURE_ACTIVITE = variable('natureActiviteLibelle', '''$F{natureActivite} == null || $F{natureActivite}.trim().isEmpty() ? null
: String.valueOf($P{LIBELLES}.getOrDefault($F{natureActivite}, $F{natureActivite}))''')

# Rubrique 3, seconde question : une RESTITUTION rend des blocs, elle n'en demande pas. Les
# libellés qui parlent de blocs « sollicités » basculent alors sur « restitués ».
V_RESTITUTION = variable('restitution', 'Boolean.valueOf("RESTITUTION".equals($F{typeOperation}))', 'java.lang.Boolean')

V_TYPE_OPERATION = variable('typeOperationLibelle', '''$F{typeOperation} == null || $F{typeOperation}.trim().isEmpty() ? null
: String.valueOf($P{LIBELLES}.getOrDefault($F{typeOperation}, $F{typeOperation}))''')

# Les blocs saisis, dans l'ordre de préférence (rang croissant, sans rang à la fin) ; une ligne
# sans bloc est ignorée. Chaque ligne est normalisée pour les sous-datasets typés : bloc et
# blocAttribue en texte (un bloc reste une chaîne : « 062 » n'est pas « 62 »), rang en entier
# (un rang illisible, « abc », est retiré).
V_BLOCS_TRIES = variable('blocsTries', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return "[]"; }}
  try {{
    {OM} om = new {OM}();
    {JN} n = om.readTree(t);
    if (n == null || !n.isArray()) {{ return "[]"; }}
    java.util.List<{JN}> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      if (e != null && e.isObject() && e.get("bloc") != null && e.get("bloc").isValueNode() && !e.get("bloc").isNull()
          && !e.get("bloc").asText().trim().isEmpty()) {{
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("bloc", e.get("bloc").asText().trim());
        {JN} r = e.get("rang");
        int rang = r != null && (r.isNumber() || r.isTextual()) ? r.asInt(Integer.MIN_VALUE) : Integer.MIN_VALUE;
        if (rang != Integer.MIN_VALUE) {{ o.put("rang", rang); }}
        {JN} c = e.get("blocAttribue");
        if (c != null && c.isValueNode() && !c.isNull() && !c.asText().trim().isEmpty()) {{ o.put("blocAttribue", c.asText().trim()); }}
        l.add(o);
      }}
    }}
    l.sort(java.util.Comparator.<{JN}>comparingInt(e -> e.get("rang") != null && !e.get("rang").isNull()
        ? e.get("rang").asInt(Integer.MAX_VALUE) : Integer.MAX_VALUE));
    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    for ({JN} e : l) {{ a.add(e); }}
    return a.toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).apply($F{{blocs}})''')

V_NOMBRE_BLOCS = variable('nombreBlocs', f'''((java.util.function.Function<String, Integer>) t -> {{
  try {{ return new {OM}().readTree(t).size(); }} catch (Exception ex) {{ return 0; }}
}}).apply($V{{blocsTries}})''', 'java.lang.Integer')

# « 1)  062      2)  063 » : les blocs par préférence, sur une ligne. Rang et bloc sont liés par
# des espaces insécables : une longue liste passe à la ligne entre deux blocs, jamais entre
# « 9) » et son bloc.
V_BLOCS_LISTE = variable('blocsListe', f'''((java.util.function.Function<String, String>) t -> {{
  try {{
    java.util.List<String> l = new java.util.ArrayList<>();
    int i = 0;
    for ({JN} e : new {OM}().readTree(t)) {{
      i++;
      int rang = e.get("rang") != null && !e.get("rang").isNull() ? e.get("rang").asInt(i) : i;
      l.add(rang + ")\\u00A0\\u00A0" + e.get("bloc").asText().trim().replace(' ', '\\u00A0'));
    }}
    return String.join("      ", l);
  }} catch (Exception ex) {{ return ""; }}
}}).apply($V{{blocsTries}})''')

# Le tableau « Blocs à attribuer » saisi à l'Étude technique (DemandePq.attributions, depuis le
# 21/10/2026). Le rapport et la décision seulement : la décharge et la fiche, déjà déployées, ne
# changent pas.
CHAMP_ATTRIBUTIONS = champ('attributions', 'attributions')

# Les blocs que l'ARCEP attribue : le tableau « Blocs à attribuer » saisi par le technicien à
# l'Étude technique (attributions[], dans l'ordre du tableau). Un dossier antérieur, qui n'a que
# le bloc attribué ligne à ligne, est lu dans blocs[].blocAttribue. Aucun bloc n'est déduit des
# blocs demandés : sans bloc attribué, le rapport et la décision le disent (même règle qu'en USSD).
V_BLOCS_ATTRIBUES = variable('blocsAttribuesJson', f'''((java.util.function.BiFunction<String, String, String>) (attributions, blocs) -> {{
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ArrayNode a = om.createArrayNode();
    {JN} n = attributions == null || attributions.trim().isEmpty() ? null : om.readTree(attributions);
    if (n != null && n.isArray()) {{
      java.util.List<{JN}> l = new java.util.ArrayList<>();
      for ({JN} e : n) {{
        if (e != null && e.isObject() && e.get("bloc") != null && e.get("bloc").isValueNode() && !e.get("bloc").isNull()
            && !e.get("bloc").asText().trim().isEmpty()) {{ l.add(e); }}
      }}
      l.sort(java.util.Comparator.<{JN}>comparingInt(e -> e.get("rang") != null && (e.get("rang").isNumber() || e.get("rang").isTextual())
          ? e.get("rang").asInt(Integer.MAX_VALUE) : Integer.MAX_VALUE));
      for ({JN} e : l) {{
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("bloc", e.get("bloc").asText().trim());
        a.add(o);
      }}
    }}
    if (a.size() == 0) {{
      for ({JN} e : om.readTree(blocs)) {{
        {JN} c = e.get("blocAttribue");
        if (c == null || c.isNull() || c.asText().trim().isEmpty()) {{ continue; }}
        com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
        o.put("bloc", c.asText().trim());
        a.add(o);
      }}
    }}
    return a.toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).apply($F{{attributions}}, $V{{blocsTries}})''')

V_NOMBRE_ATTRIBUES = variable('nombreAttribues', f'''((java.util.function.Function<String, Integer>) t -> {{
  try {{ return new {OM}().readTree(t).size(); }} catch (Exception ex) {{ return 0; }}
}}).apply($V{{blocsAttribuesJson}})''', 'java.lang.Integer')

VARIABLES_PQ = [V_NATURE_ACTIVITE, V_RESTITUTION, V_TYPE_OPERATION, V_BLOCS_TRIES, V_NOMBRE_BLOCS, V_BLOCS_LISTE]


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


REF_ANTERIEURE = '$F{referenceAutorisationAnterieure} != null && !$F{referenceAutorisationAnterieure}.trim().isEmpty()'
NATURE_ACTIVITE = '$V{natureActiviteLibelle} == null ? "—" : $V{natureActiviteLibelle}'
# La référence antérieure accompagne le renouvellement ; pour une restitution, elle est imprimée
# avec le type d'opération (TYPE_OPERATION) et pas deux fois.
NATURE_DEMANDE = f'''($F{{natureDemande}} == null ? "—" : (String) $P{{LIBELLES}}.getOrDefault($F{{natureDemande}}, $F{{natureDemande}}))
+ ("RENOUVELLEMENT".equals($F{{natureDemande}}) && !$V{{restitution}} && {REF_ANTERIEURE} ? " (autorisation échue : " + $F{{referenceAutorisationAnterieure}}.trim() + ")" : "")'''
TYPE_OPERATION = f'''($V{{typeOperationLibelle}} == null ? "—" : $V{{typeOperationLibelle}})
+ ($V{{restitution}} && {REF_ANTERIEURE} ? " (autorisation concernée : " + $F{{referenceAutorisationAnterieure}}.trim() + ")" : "")'''
BLOCS_LISTE = '$V{blocsListe} == null || $V{blocsListe}.isEmpty() ? "—" : $V{blocsListe}'
LIBELLE_BLOCS = '$V{restitution} ? "BPQ restitué(s)" : "BPQ sollicité(s) par préférence"'
NOMBRE_BLOCS = '$V{nombreBlocs} > 0 ? String.valueOf($V{nombreBlocs}) : "—"'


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


def ligne(y, libelle, valeur, gras=False, print_when=None, libelle_expr=False):
    """Une ligne libellé | valeur ; libelle_expr=True quand le libellé est une expression."""
    lib = libelle if libelle_expr else '"%s"' % libelle
    return _cadre(y, _libelle(0, 200, lib) + _valeur(200, 331, valeur, gras), print_when)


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


def table_blocs(y, ds, source_var, colonnes, print_when):
    """Tableau des blocs (même composant que les sites du Réseau et les codes de l'USSD)."""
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
            f'{T4}<textFieldExpression><![CDATA[{texte_}]]></textFieldExpression>\n'
            f'{T3}</textField>\n')


def sous_titre(y, texte_expr, print_when):
    """Un intitulé à l'intérieur d'une rubrique (« Blocs à attribuer… ») : gras, sans le fond d'une
    section numérotée ; il ne prend pas de place quand il ne s'imprime pas."""
    return (f'{T3}<textField textAdjust="StretchHeight" isBlankWhenNull="true">\n'
            f'{T4}<reportElement positionType="Float" x="12" y="{y}" width="531" height="16" isRemoveLineWhenBlank="true" uuid="@">\n'
            f'{T5}<printWhenExpression><![CDATA[{print_when}]]></printWhenExpression>\n'
            f'{T4}</reportElement>\n'
            f'{T4}<textElement textAlignment="Left" verticalAlignment="Middle" markup="none">\n'
            f'{T5}<font size="9" isBold="true"/>\n'
            f'{T4}</textElement>\n'
            f'{T4}<textFieldExpression><![CDATA[{texte_expr}]]></textFieldExpression>\n'
            f'{T3}</textField>\n')


def sous_dataset(nom, champs):
    corps = ''.join(champ(n, c, k, tab='\t\t') for n, c, k in champs)
    return f'\t<subDataset name="{nom}" uuid="@">\n{corps}\t</subDataset>\n'


def cases(cadre_reseau, libelle, premier, second):
    """La ligne à deux cases du Réseau (« Nature du réseau » : privé / ouvert au public) reprise
    pour une question à deux réponses du formulaire PQ. premier et second : (condition, texte).
    Les cases sont décalées (362 au lieu de 302) pour les libellés plus longs du formulaire."""
    c = un(cadre_reseau, '<text><![CDATA[Nature du réseau]]></text>', '<text><![CDATA[%s]]></text>' % libelle)
    c = un(c, '"PRIVE".equals($F{natureReseau})', premier[0])
    c = un(c, '<text><![CDATA[Réseau privé]]></text>', '<text><![CDATA[%s]]></text>' % premier[1])
    c = un(c, 'x="224" y="0" width="70"', 'x="224" y="0" width="130"')
    c = un(c, 'x="302" y="3"', 'x="362" y="3"')
    c = un(c, '"OUVERT_AU_PUBLIC".equals($F{natureReseau})', second[0])
    c = un(c, '<text><![CDATA[Réseau ouvert au public]]></text>', '<text><![CDATA[%s]]></text>' % second[1])
    return un(c, 'x="316" y="0" width="110"', 'x="376" y="0" width="150"')


# ------------------------------------------------------------------ rubriques PQ communes

def bande_ressource(numero, y0=8):
    """Rubrique 4 du formulaire (« Ressource sollicitée ») : les BPQ par préférence, ou les BPQ
    rendus pour une restitution."""
    corps, y = empiler([
        section(f'"{numero}. RESSOURCE " + ($V{{restitution}} ? "RESTITUÉE" : "SOLLICITÉE")', y0),
        ligne(0, LIBELLE_BLOCS, BLOCS_LISTE, gras=True, libelle_expr=True),
    ], y0)
    # Prevent : la rubrique change de page d'un bloc plutôt que d'y laisser une ligne coupée
    return bande(corps, y)


def bande_etat_utilisation(numero, y0=10):
    """Le rapport d'utilisation des blocs existants (« en cas d'extension », rubrique 3), en entier."""
    corps, y = empiler([
        section(f'"{numero}. ÉTAT D’UTILISATION DES BLOCS EXISTANTS"', y0),
        ligne(0, 'Rapport sur l’utilisation des blocs déjà attribués', texte('etatUtilisationBlocs')),
    ], y0)
    # Prevent et non Stretch (services de l'USSD) : un texte de quelques lignes passe entier en page
    # suivante au lieu de s'y couper ; plus long qu'une page, il se coupe quand même.
    return bande(corps, y)


def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Pq', 'Reseau'), 'name="%s"' % nom)
    ancien = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
    s = un(s, ancien, 'Demande de blocs de numéros (PQ)', n=s.count(ancien))
    return libelles_pq(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    hors_commentaire = re.sub(r'<!--.*?-->', '', s, flags=re.S)  # l'en-tête peut citer le Réseau et l'USSD
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsSites', 'dsLiaisons', 'RESEAU',
                     'Ussd', 'USSD', '$F{codes}', 'codesTries', 'natureActivitePrecision', 'uuid="@"']:
        assert interdit not in hors_commentaire, (nom, interdit)
    os.makedirs(DEST, exist_ok=True)
    cible = os.path.join(DEST, nom + '.jrxml')
    io.open(cible, 'w', encoding='utf-8', newline='\n').write(s)
    print(nom, '->', cible, len(s), 'caractères')


def champs_reseau_hors(s, *noms):
    for n in noms:
        s = retirer(s, 'field', n)
    return s


def avec_champs_et_variables(s, variables, champs_en_plus=''):
    s = inserer_avant(s, '\t<variable ', CHAMPS_PQ + champs_en_plus)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargePq

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargePq', '''
  DechargePq : accusé de réception d'une demande de blocs de numéros (PQ) (DRRRS, DemandePq),
  produit par l'événement kernel du même nom sur l'« Accepter » de la Numérotation. Même mise en
  page que DechargeReseau ; les rubriques sont celles du formulaire officiel PQ : nature de
  l'activité (mobile ou fixe) et type d'opération (attribution ou restitution), rubrique 3 ;
  BPQ sollicités ou restitués, rubrique 4.
  Données : le JSON du dossier (variable Flowable « data », DemandePqOutputDTO).
  L'état d'utilisation des blocs existants, texte libre sans limite, est abrégé à deux lignes
  environ (« … (texte intégral au dossier) ») : seule la liste des pièces reçues allonge alors la
  page, comme pour le Réseau et l'USSD.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, VARIABLES_PQ)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    # 1. identification : la nature d'activité (celle de la fiche client) laisse la place à celle
    # du formulaire, rubrique 3, dans l'objet de la demande
    ident = b[1]
    f = [c for c in cadres(ident) if '"Nature d\'activité"' in c]
    assert len(f) == 1
    ident = un(ident.replace(f[0], ''), '<band height="167"', '<band height="151"')
    # 2. objet : les deux questions de la rubrique 3 en cases, comme le formulaire ; la nature de
    # la demande (hors formulaire, gardée pour le module) ; la référence antérieure pour un
    # renouvellement ou une restitution ; l'état d'utilisation (abrégé) ; les frais.
    objet = cadres(b[2])
    assert 'Nature du réseau' in objet[0]
    activite = cases(objet[0], 'Nature de l’activité',
                     ('"TELEPHONIE_MOBILE".equals($F{natureActivite})', 'Réseau de téléphonie mobile'),
                     ('"TELEPHONIE_FIXE".equals($F{natureActivite})', 'Réseau de téléphonie fixe'))
    operation = cases(objet[0], 'Il s’agit',
                      ('"ATTRIBUTION".equals($F{typeOperation})', 'Demande d’attribution'),
                      ('"RESTITUTION".equals($F{typeOperation})', 'Restitution'))
    nature_dem = un(un(objet[1], 'Nouveau réseau', 'Nouvelle demande'), 'x="224" y="0" width="70"', 'x="224" y="0" width="76"')
    renouv, frais = objet[2], objet[5]
    assert '"Autorisation échue (renouvellement)"' in renouv and '"Frais de dossier"' in frais
    renouv = un(renouv, '<printWhenExpression><![CDATA["RENOUVELLEMENT".equals($F{natureDemande})]]></printWhenExpression>',
                '<printWhenExpression><![CDATA["RENOUVELLEMENT".equals($F{natureDemande}) || $V{restitution}]]></printWhenExpression>')
    renouv = un(renouv, '<textFieldExpression><![CDATA["Autorisation échue (renouvellement)"]]></textFieldExpression>',
                '<textFieldExpression><![CDATA[$V{restitution} ? "Autorisation concernée (restitution)" : "Autorisation échue (renouvellement)"]]></textFieldExpression>')
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'), activite.lstrip('\n') + '\n', operation.lstrip('\n') + '\n',
                        nature_dem.lstrip('\n') + '\n', renouv.lstrip('\n') + '\n',
                        ligne(0, 'État d’utilisation des blocs existants', abrege('etatUtilisationBlocs')),
                        frais.lstrip('\n') + '\n'])
    objet_b = bande(corps, y, split='Stretch')
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER PQ N ')
    s = tete + b[0] + ident + objet_b + bande_ressource(3) + b[4] + confirm + queue
    finir(s, 'DechargePq')


# ------------------------------------------------------------------ RapportTechniquePq

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniquePq', '''
  RapportTechniquePq : rapport technique d'une demande de blocs de numéros (PQ) (DRRRS,
  DemandePq), produit par l'événement kernel du même nom sur « Pour Validation » de l'Étude
  Technique. Même mise en page que RapportTechniqueReseau : caractéristiques de la demande, BPQ
  sollicités puis blocs à attribuer saisis par le technicien (attributions[] ; pour un dossier
  antérieur, blocs[].blocAttribue), état d'utilisation des blocs existants, conclusion, visas.
  Pour une restitution, le tableau liste les BPQ restitués, sans blocs à attribuer.
  La conclusion et les visas forment une seule bande : ils changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', sous_dataset('dsBlocs', [('rang', 'rang', 'java.lang.Integer'),
                                                                     ('bloc', 'bloc', 'java.lang.String')])
                      + sous_dataset('dsAttributions', [('bloc', 'bloc', 'java.lang.String')]))
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, VARIABLES_PQ + [V_BLOCS_ATTRIBUES, V_NOMBRE_ATTRIBUES], CHAMP_ATTRIBUTIONS)
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DEMANDE"', 10),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
        ligne(0, 'Il s’agit', TYPE_OPERATION),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
    ], 10)
    # Les BPQ sollicités par préférence, puis les blocs que le technicien attribue (un tableau à
    # part depuis le 21/10/2026) ; une restitution liste les BPQ rendus et n'attribue rien.
    blocs = (section('"2. BLOCS BPQ " + ($V{restitution} ? "RESTITUÉS" : "SOLLICITÉS") + " (" + $V{nombreBlocs} + ")"', 10)
             + aucun(27, '"Aucun bloc saisi."', '$V{nombreBlocs} == 0')
             + table_blocs(25, 'dsBlocs', '$V{blocsTries}', [
                 ('Rang de préférence', 110, '$F{rang} != null ? String.valueOf($F{rang}) : String.valueOf($V{REPORT_COUNT})', 'Center', False),
                 ('BPQ sollicité', 421, '$F{bloc} != null ? $F{bloc} : "—"', 'Center', True),
             ], '$V{nombreBlocs} > 0 && !$V{restitution}')
             + table_blocs(25, 'dsBlocs', '$V{blocsTries}', [
                 ('N°', 110, '$V{REPORT_COUNT}', 'Center', False),
                 ('BPQ restitué', 421, '$F{bloc} != null ? $F{bloc} : "—"', 'Center', True),
             ], '$V{nombreBlocs} > 0 && $V{restitution}')
             + sous_titre(66, '"Blocs BPQ à attribuer par l’ARCEP (" + $V{nombreAttribues} + ")"', '!$V{restitution}')
             + aucun(84, '"Aucun bloc à attribuer n’est saisi."', '!$V{restitution} && $V{nombreAttribues} == 0')
             + table_blocs(82, 'dsAttributions', '$V{blocsAttribuesJson}', [
                 ('N°', 110, '$V{REPORT_COUNT}', 'Center', False),
                 ('Bloc BPQ à attribuer', 421, '$F{bloc} != null ? $F{bloc} : "—"', 'Center', True),
             ], '!$V{restitution} && $V{nombreAttribues} > 0'))
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER PQ N ')
    # La partie de longueur variable (blocs, état d'utilisation) précède la conclusion : celle-ci
    # et les visas forment une seule bande Prevent, pour que les visas ne partent jamais seuls.
    assert '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"' in b[4] and 'DOSSIER TRAITÉ PAR' in signes
    s = (tete + b[0] + bande(caract, y) + bande(blocs, 122, 'Stretch') + bande_etat_utilisation(3)
         + accoler(b[4], signes) + queue)
    finir(s, 'RapportTechniquePq')


# ------------------------------------------------------------------ FicheFacturationPq

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationPq', '''
  FicheFacturationPq : fiche de facturation d'une demande de blocs de numéros (PQ) (DRRRS,
  DemandePq), produite par l'événement kernel du même nom sur « Pour Validation » d'« Établir
  l'Ordre de Recette ». Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandePqOutputDTO), complété au besoin par le front :
    lignesFacturation[] (designation, codeNature, quantite, prixUnitaire, montant),
    montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte une ligne unique : « Frais de dossier — attribution de
  bloc de numéros (PQ) » au montant de fraisDossier (code nature : codeNatureFraisDossier).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           '''    l.put("designation", "Frais de dossier — attribution de bloc de numéros (PQ)");''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER PQ N ')
    # les variables PQ avant lignesJson (ordre d'évaluation)
    s = inserer_avant(s, '\t<variable ', CHAMPS_PQ)
    s = inserer_avant(s, '\t<variable name="lignesJson"', ''.join(VARIABLES_PQ))
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    objet = cadres(b[2])
    assert '"Nature de la demande"' in objet[1]
    # pour une restitution, la référence antérieure s'imprime avec le type d'opération, pas ici
    nature_dem = un(objet[1], '"RENOUVELLEMENT".equals($F{natureDemande}) && $F{referenceAutorisationAnterieure} != null',
                    '"RENOUVELLEMENT".equals($F{natureDemande}) && !$V{restitution} && $F{referenceAutorisationAnterieure} != null')
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'), nature_dem.lstrip('\n') + '\n',
                        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE),
                        ligne(0, 'Il s’agit', TYPE_OPERATION),
                        ligne(0, LIBELLE_BLOCS, BLOCS_LISTE, libelle_expr=True),
                        ligne(0, 'Nombre de blocs BPQ', NOMBRE_BLOCS)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationPq')


# ------------------------------------------------------------------ AttestationPq

TEXTE_JURIDIQUE = ('La présente décision est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise et du plan national de numérotation. Les blocs '
                   'de numéros attribués sont personnels et ne peuvent être cédés. Ils sont exploités sur le seul réseau '
                   'désigné ci-dessus, au format à neuf chiffres du plan national de numérotation (A X B P Q M C D U) ; '
                   'toute modification de leur usage requiert l’avis préalable de l’ARCEP. Un bloc non exploité peut '
                   'être retiré par l’ARCEP.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationPq', '''
  AttestationPq : décision d'attribution de blocs de numéros (PQ) (DRRRS, DemandePq), mise en page
  comme AttestationReseau (certificat d'une page), générée par l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0042-08-10-2026 ») imprimé « 0042/ATT/PQ/ARCEP/2026 ».
  Blocs attribués : le tableau « Blocs à attribuer » saisi par le technicien à l'Étude technique
  (attributions[]) ; pour un dossier antérieur, les blocs[].blocAttribue renseignés. Les mêmes
  que sur le rapport technique. Sans aucun bloc attribué, la rubrique 3 porte
  « Aucun bloc attribué » et un bandeau rouge sous le titre signale la décision comme à ne pas
  signer ; de même pour un dossier de restitution, que ce modèle d'attribution ne couvre pas.
  Le texte juridique et les signatures forment une seule bande : quand la liste des blocs est
  longue, ils passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', sous_dataset('dsAttribues', [('bloc', 'bloc', 'java.lang.String')]))
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur la décision.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/ATT/PQ/ARCEP/$2"')
    s = avec_champs_et_variables(s, VARIABLES_PQ + [V_BLOCS_ATTRIBUES, V_NOMBRE_ATTRIBUES], CHAMP_ATTRIBUTIONS)
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"', '"DÉCISION D’ATTRIBUTION\\nDE BLOC DE NUMÉROS"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») sert ici à signaler une
    # décision sans bloc attribué, ou un dossier de restitution ; il ne prend pas de place quand
    # il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})', '$V{nombreAttribues} == 0 || $V{restitution}')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '$V{restitution} ? "Dossier de restitution : ce modèle ne vaut que pour une attribution. Décision à ne pas signer en l’état."'
                 ' : "Aucun bloc attribué n’est saisi sur le dossier : décision à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE LA DÉCISION"'),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        # une attribution va sans dire sous ce titre ; seule une restitution est rappelée, avec
        # l'autorisation concernée, pour expliquer le bandeau rouge
        ligne(0, 'Il s’agit', TYPE_OPERATION, print_when='$V{restitution}'),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
        ligne(0, 'Bloc(s) de numéros attribué(s)', '$V{nombreAttribues} == 0 ? "Aucun bloc attribué" : $V{nombreAttribues} + " bloc(s), détaillé(s) ci-dessous"'),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    blocs = (section('"3. BLOCS DE NUMÉROS ATTRIBUÉS"')
             + aucun(25, '"Aucun bloc attribué n’est renseigné sur le dossier."', '$V{nombreAttribues} == 0')
             + table_blocs(23, 'dsAttribues', '$V{blocsAttribuesJson}', [
                 ('N°', 40, '$V{REPORT_COUNT}', 'Center', False),
                 ('Bloc BPQ attribué', 491, '$F{bloc} != null ? $F{bloc} : "—"', 'Center', True),
             ], '$V{nombreAttribues} > 0'))
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N "', '"ARCEP - ATTRIBUTION BLOCS PQ N "')
    # Les blocs, de longueur variable, précèdent le texte juridique (qui renvoie au « réseau désigné
    # ci-dessus ») : texte et signatures forment une seule bande Prevent, pour que les signatures
    # ne partent jamais seules en page 2.
    assert 'La présente décision' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y) + bande(blocs, 59, 'Stretch') + accoler(legal, signes) + queue
    finir(s, 'AttestationPq')


if __name__ == '__main__':
    decharge()
    rapport()
    fiche()
    attestation()

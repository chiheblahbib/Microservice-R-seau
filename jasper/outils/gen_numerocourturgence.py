# Génère les quatre modèles Jasper Numéro Court Urgences à partir des modèles Réseau de drrrs-back/jasper,
# par la même méthode que gen_ussd.py (et gen_numerocourt.py, son voisin le plus proche) : même mise en
# page, mêmes en-têtes, signatures et QR ; les rubriques propres au réseau (nature du réseau, types,
# services, sites, liaisons) sont remplacées par celles du formulaire officiel « Demande d'attribution
# d'un numéro court de service d'urgence » (rubrique 3, nature de l'activité ; rubrique 4, spécification
# de services) et par les champs réels de DemandeNumeroCourtUrgenceOutputDTO (descriptionService,
# numeroSouhaite, numeroAttribue, numerosRattachement[], trafic, point focal).
# Pas de type de numéro, de mode d'exploitation ni de redevance : les appels vers un numéro d'urgence
# sont gratuits pour les appelants et le formulaire n'a pas d'annexe tarifaire.
#   python gen_numerocourturgence.py           -> écrit DechargeNumeroCourtUrgence,
#                                                  RapportTechniqueNumeroCourtUrgence,
#                                                  FicheFacturationNumeroCourtUrgence,
#                                                  AttestationNumeroCourtUrgence dans drrrs-back/jasper
#                                                  s'il est rangé dans jasper/outils (comme gen_ussd.py),
#                                                  sinon dans build/ à côté de lui
#   python gen_numerocourturgence.py --dest D  -> les écrit dans D
import io, os, re, sys, uuid

ICI = os.path.dirname(os.path.abspath(__file__))
JASPER = r'C:\Users\chyhe\Desktop\Arcep Original\DRRS\drrrs-back\jasper'
DEFAUT = JASPER if os.path.normcase(os.path.dirname(ICI)) == os.path.normcase(JASPER) else os.path.join(ICI, 'build')
DEST = sys.argv[sys.argv.index('--dest') + 1] if '--dest' in sys.argv else DEFAUT
T3, T4, T5, T6 = '\t' * 3, '\t' * 4, '\t' * 5, '\t' * 6


def long(p):
    """Chemin Windows long (au-delà de 260 caractères, comme ceux du dossier temporaire)."""
    return chr(92) * 2 + '?' + chr(92) + os.path.normpath(os.path.abspath(p)) if os.name == 'nt' else p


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

# Repris de numerocourturgence-vocabulaire.ts (NATURES_DEMANDE, NATURES_ACTIVITE, PORTEES_RESEAU,
# TYPES_EXPLOITATION), mêmes libellés que l'écran. « Services publics de communications électroniques »
# au pluriel, comme le formulaire officiel (le Numéro Court dit « Service public »).
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"TELEPHONIE_MOBILE", "Réseau de téléphonie mobile"},
	{"TELEPHONIE_FIXE", "Réseau de téléphonie fixe"},
	{"AUTRE", "Autre réseau ou service"},
	{"NOUVEAU_RESEAU", "Nouveau réseau"},
	{"EXTENSION_RESEAU", "Extension de réseau"},
	{"SERVICE_PUBLIC", "Services publics de communications électroniques"},
	{"AUTRE_SERVICE", "Autre service"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_numerocourturgence(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du service numerocourturgence (repris de numerocourturgence-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données Numéro Court Urgences

CHAMPS_NCU = (champ('natureActivite', 'natureActivite')
              + champ('natureActivitePrecision', 'natureActivitePrecision')
              + champ('porteeReseau', 'porteeReseau')
              + champ('periodeAttribution', 'periodeAttribution')
              + champ('descriptionService', 'descriptionService')
              + champ('numeroSouhaite', 'numeroSouhaite')
              + champ('numeroAttribue', 'numeroAttribue')
              + champ('numerosRattachement', 'numerosRattachement')
              + champ('typeExploitation', 'typeExploitation')
              # cases à cocher : lues en texte (« true »), ce qui tolère aussi un "true" entre guillemets
              + champ('traficDonnees', 'traficDonnees')
              + champ('traficVoix', 'traficVoix')
              + champ('traficSms', 'traficSms')
              + champ('traficAutres', 'traficAutres')
              + champ('traficAutresPrecision', 'traficAutresPrecision')
              + champ('pointFocalNom', 'pointFocalNom')
              + champ('pointFocalPrenoms', 'pointFocalPrenoms')
              + champ('pointFocalEmail', 'pointFocalEmail')
              + champ('pointFocalTelephone', 'pointFocalTelephone'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'


def lib(c):
    """Libellé d'une énumération, « — » si vide ; une valeur inconnue s'imprime telle quelle."""
    return (f'$F{{{c}}} == null || $F{{{c}}}.trim().isEmpty() ? "—"\n'
            f': String.valueOf($P{{LIBELLES}}.getOrDefault($F{{{c}}}.trim(), $F{{{c}}}.trim()))')


def texte(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


def abrege(champ_, maxi=160, coupe=125):
    """Texte libre ramené à deux lignes environ (accusé de réception) : blancs et retours à la
    ligne réduits à une espace ; au-delà de maxi caractères, coupé au dernier mot avant coupe.
    Repris tel quel de gen_ussd.py (services et tarif de la décharge USSD)."""
    return ('((java.util.function.Function<String, String>) t -> {\n'
            '  if (t == null || t.trim().isEmpty()) { return "—"; }\n'
            '  String s = t.trim().replaceAll("\\\\s+", " ");\n'
            f'  if (s.length() <= {maxi}) {{ return s; }}\n'
            f'  int i = s.lastIndexOf(\' \', {coupe});\n'
            f'  return s.substring(0, i > {coupe // 2} ? i : {coupe}) + " … (texte intégral au dossier)";\n'
            f'}}).apply($F{{{champ_}}})')


# « Autre réseau ou service : <précision> » quand la case Autre est cochée et précisée.
V_NATURE_ACTIVITE = variable('natureActiviteLibelle', '''$F{natureActivite} == null || $F{natureActivite}.trim().isEmpty() ? null
: String.valueOf($P{LIBELLES}.getOrDefault($F{natureActivite}.trim(), $F{natureActivite}.trim()))
  + ("AUTRE".equals($F{natureActivite}.trim()) && $F{natureActivitePrecision} != null && !$F{natureActivitePrecision}.trim().isEmpty()
     ? " : " + $F{natureActivitePrecision}.trim() : "")''')

# Le numéro court de service d'urgence attribué par l'ARCEP (champ simple, saisi à l'Étude technique) :
# une valeur vide ou faite de blancs vaut « non attribué » (l'écran l'efface en envoyant une chaîne
# vide). Rien n'est déduit du numéro souhaité, qui n'est que la demande.
V_NUMERO = variable('numeroCourt', '$F{numeroAttribue} == null || $F{numeroAttribue}.trim().isEmpty() ? null : $F{numeroAttribue}.trim()')

# Les numéros longs ou fixes de rattachement (numerosRattachement[].numero), dans l'ordre de saisie,
# séparés par des virgules ; une entrée vide, nulle ou en double est ignorée. Les blancs d'un numéro
# deviennent insécables : un numéro (« 011 76 07 21 ») ne se coupe jamais en fin de ligne.
V_RATTACHEMENT = variable('rattachementListe', rf'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return ""; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return ""; }}
    java.util.List<String> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      {JN} v = e != null && e.isObject() ? e.get("numero") : e;
      if (v == null || v.isNull() || !v.isValueNode()) {{ continue; }}
      String s = v.asText().trim().replaceAll("\\s+", "\u00A0");
      if (!s.isEmpty() && !l.contains(s)) {{ l.add(s); }}
    }}
    return String.join(", ", l);
  }} catch (Exception ex) {{ return ""; }}
}}).apply($F{{numerosRattachement}})''')

# Le trafic à écouler : les cases cochées, dans l'ordre du formulaire ; « Autre : <précision> ».
V_TRAFIC = variable('traficListe', r'''((java.util.function.Function<String[], String>) a -> {
  java.util.List<String> l = new java.util.ArrayList<>();
  String[] noms = {"Données", "Voix", "SMS"};
  for (int i = 0; i < 3; i++) { if (a[i] != null && "true".equalsIgnoreCase(a[i].trim())) { l.add(noms[i]); } }
  if (a[3] != null && "true".equalsIgnoreCase(a[3].trim())) {
    String p = a[4] == null ? "" : a[4].trim().replaceAll("\\s+", " ");
    l.add(p.isEmpty() ? "Autre" : "Autre : " + p);
  }
  return String.join(", ", l);
}).apply(new String[] {$F{traficDonnees}, $F{traficVoix}, $F{traficSms}, $F{traficAutres}, $F{traficAutresPrecision}})''')

# Le point focal (rubrique 4) : « Nom Prénoms — courriel — téléphone », sans les parties vides.
V_POINT_FOCAL = variable('pointFocal', r'''((java.util.function.Function<String[], String>) a -> {
  String[] v = new String[4];
  for (int i = 0; i < 4; i++) { v[i] = a[i] == null ? "" : a[i].trim().replaceAll("\\s+", " "); }
  java.util.List<String> l = new java.util.ArrayList<>();
  String nom = (v[0] + " " + v[1]).trim();
  if (!nom.isEmpty()) { l.add(nom); }
  if (!v[2].isEmpty()) { l.add(v[2]); }
  if (!v[3].isEmpty()) { l.add(v[3]); }
  return String.join(" — ", l);
}).apply(new String[] {$F{pointFocalNom}, $F{pointFocalPrenoms}, $F{pointFocalEmail}, $F{pointFocalTelephone}})''')

# Une ligne pour les tableaux du rapport et de la décision (même composant que les codes USSD) :
# numéro souhaité (la demande), numéro attribué (la décision), numéros de rattachement.
V_NUMERO_JSON = variable('numeroJson', f'''((java.util.function.Supplier<String>) () -> {{
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
    o.put("souhaite", $F{{numeroSouhaite}} == null || $F{{numeroSouhaite}}.trim().isEmpty() ? null : $F{{numeroSouhaite}}.trim());
    o.put("attribue", $V{{numeroCourt}});
    o.put("rattachement", $V{{rattachementListe}} == null || $V{{rattachementListe}}.isEmpty() ? null : $V{{rattachementListe}});
    return om.createArrayNode().add(o).toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).get()''')


NATURE_DEMANDE = '''($F{natureDemande} == null ? "—" : (String) $P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande}))
+ ("RENOUVELLEMENT".equals($F{natureDemande}) && $F{referenceAutorisationAnterieure} != null && !$F{referenceAutorisationAnterieure}.trim().isEmpty() ? " (autorisation échue : " + $F{referenceAutorisationAnterieure}.trim() + ")" : "")'''
NATURE_ACTIVITE = '$V{natureActiviteLibelle} == null ? "—" : $V{natureActiviteLibelle}'
PORTEE = lib('porteeReseau')
PERIODE = texte('periodeAttribution')
SOUHAITE = texte('numeroSouhaite')
EXPLOITATION = lib('typeExploitation')
DESCRIPTION = texte('descriptionService')
# Décharge seulement, pour tenir sur une page comme celle de l'USSD : la portée (« Il s'agit ») suit
# la nature de l'activité, comme sur le formulaire (« Réseau de téléphonie mobile — nouveau réseau »).
NATURE_ET_PORTEE = '''((java.util.function.BiFunction<String, String, String>) (n, p) -> {
  if (p == null || p.trim().isEmpty()) { return n == null ? "—" : n; }
  String c = p.trim();
  if (!$P{LIBELLES}.containsKey(c)) { return n == null ? c : n + " — " + c; }
  String l = String.valueOf($P{LIBELLES}.get(c));
  if (l.isEmpty()) { return n == null ? "—" : n; }
  return n == null ? l : n + " — " + l.substring(0, 1).toLowerCase(java.util.Locale.FRENCH) + l.substring(1);
}).apply($V{natureActiviteLibelle}, $F{porteeReseau})'''
TRAFIC = '$V{traficListe} == null || $V{traficListe}.isEmpty() ? "—" : $V{traficListe}'
POINT_FOCAL = '$V{pointFocal} == null || $V{pointFocal}.isEmpty() ? "—" : $V{pointFocal}'
RATTACHEMENT = '$V{rattachementListe} == null || $V{rattachementListe}.isEmpty() ? "—" : $V{rattachementListe}'
NUMERO = '$V{numeroCourt} == null ? "—" : $V{numeroCourt}'

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_NCU = 'Demande d’attribution d’un numéro court de service d’urgence'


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
    """paires : (libellé, expression, largeur libellé, largeur valeur, gras) ; total 531."""
    assert sum(p[2] + p[3] for p in paires) == 531
    x, contenu = 0, ''
    for i, (lib_, expr, wl, wv, gras) in enumerate(paires):
        contenu += _libelle(x, wl, '"%s"' % lib_, separe=i > 0) + _valeur(x + wl, wv, expr, gras)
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


DS_NUMERO = sous_dataset('dsNumero', [('souhaite', 'souhaite', 'java.lang.String'),
                                      ('attribue', 'attribue', 'java.lang.String'),
                                      ('rattachement', 'rattachement', 'java.lang.String')])


def col(c):
    return f'$F{{{c}}} != null ? $F{{{c}}} : "—"'


# ------------------------------------------------------------------ bandes communes

def lignes_services():
    """Rubrique 4 du formulaire, hors le numéro lui-même : description du service d'urgence (en
    entier), type d'exploitation, trafic à écouler, point focal."""
    return [ligne(0, 'Description du service d’urgence', DESCRIPTION),
            ligne(0, 'Type d’exploitation', EXPLOITATION),
            ligne(0, 'Trafic à écouler', TRAFIC),
            ligne(0, 'Point focal', POINT_FOCAL)]


def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('NumeroCourtUrgence', 'Reseau'), 'name="%s"' % nom)
    s = un(s, TITRE_RESEAU, TITRE_NCU, n=s.count(TITRE_RESEAU))
    return libelles_numerocourturgence(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsSites', 'dsLiaisons',
                     'DOSSIER RESEAU', 'RESEAU PRIVE', 'AUT/RP', 'Ussd', 'USSD', 'ussd', 'Mmsi', 'MMSI',
                     'ATT/NC/', 'typeNumero', 'modeExploitation', 'typeFacturation', 'redevance', 'Redevance',
                     'uuid="@"']:
        assert interdit not in s, (nom, interdit)
    # Le Numéro Court (sans « Urgence ») est un autre type : aucun de ses noms ne doit subsister.
    for motif in [r'NumeroCourt(?!Urgence)', r'numerocourt(?!urgence)', r'NUMERO COURT N ']:
        assert not re.search(motif, s), (nom, motif)
    # Hors du commentaire d'en-tête (qui nomme le modèle Réseau d'origine), des libellés (« Réseau de
    # téléphonie mobile », « Nouveau réseau »…, ceux du formulaire) et du champ porteeReseau, plus aucun
    # « réseau » : rien du Réseau ne doit subsister (« Nature du réseau », « SITES DU RÉSEAU »…).
    controle = re.sub(r'<!--.*?-->', '', s, count=1, flags=re.S)
    i = controle.index('<parameter name="LIBELLES"')
    controle = controle[:i] + controle[controle.index('</parameter>', i):]
    controle = controle.replace('porteeReseau', '')
    reste = [controle[max(0, m.start() - 60):m.end() + 20] for m in re.finditer(r'(?i)r[ée]seau', controle)]
    assert not reste, (nom, reste)
    os.makedirs(long(DEST), exist_ok=True)
    cible = os.path.join(DEST, nom + '.jrxml')
    io.open(long(cible), 'w', encoding='utf-8', newline='\n').write(s)
    print(nom, '->', cible, len(s), 'caractères')


def champs_reseau_hors(s, *noms):
    for n in noms:
        s = retirer(s, 'field', n)
    return s


def avec_champs_et_variables(s, variables):
    s = inserer_avant(s, '\t<variable ', CHAMPS_NCU)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargeNumeroCourtUrgence

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeNumeroCourtUrgence', '''
  DechargeNumeroCourtUrgence : accusé de réception d'une demande d'attribution d'un numéro court de
  service d'urgence (DRRRS, DemandeNumeroCourtUrgence), produit par l'événement kernel du même nom sur
  l'« Accepter » de la Numérotation. Même mise en page que DechargeReseau ; les rubriques sont celles du
  formulaire officiel : nature de l'activité (3) dans l'objet de la demande, spécification de services
  (4) : description du service d'urgence, numéro souhaité, numéros de rattachement, type d'exploitation,
  trafic, point focal.
  Pour tenir sur une page avec le QR, comme DechargeReseau : la portée (« Il s'agit ») suit la nature de
  l'activité ; période souhaitée et frais de dossier partagent une ligne, numéro souhaité et numéros
  de rattachement (« Rattaché à ») aussi ; la description du service,
  texte libre sans limite, est abrégée à deux lignes environ (« … (texte intégral au dossier) ») ; le
  rapport et la décision l'impriment en entier.
  La marge est d'environ une ligne, comme sur les décharges des autres types : jusqu'à trois pièces reçues et cinq numéros
  de rattachement, la décharge tient sur une page ; au-delà (quatre pièces ou plus, six rattachements
  ou plus), la section 5 et le QR passent ensemble en page 2, sans bloc isolé (comportement admis par
  le README pour le Réseau).
  Données : le JSON du dossier (variable Flowable « data », DemandeNumeroCourtUrgenceOutputDTO).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_RATTACHEMENT, V_TRAFIC, V_POINT_FOCAL])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    # 1. identification : la nature d'activité du client (rubrique 1 du Réseau) cède la place à la
    # nature de l'activité du dossier (rubrique 3 du formulaire), imprimée dans l'objet.
    ident = b[1]
    f = [c for c in cadres(ident) if '"Nature d\'activité"' in c]
    assert len(f) == 1
    ident = un(ident.replace(f[0], ''), '<band height="167"', '<band height="151"')
    # 2. objet : nature de la demande (cases), renouvellement, rubrique 3 du formulaire (nature de
    # l'activité et « Il s'agit », période d'attribution souhaitée), frais de dossier.
    objet = cadres(b[2])
    nature_dem = un(un(objet[1], 'Nouveau réseau', 'Nouvelle demande'), 'x="224" y="0" width="70"', 'x="224" y="0" width="76"')
    renouv, frais = objet[2], objet[5]
    assert '"Autorisation échue (renouvellement)"' in renouv and '"Frais de dossier"' in frais
    m = re.search(r'<textFieldExpression><!\[CDATA\[(\$F\{fraisDossier\}.*?)\]\]></textFieldExpression>', frais, re.S)
    frais_expr = m.group(1)    # l'écriture des frais du Réseau, telle quelle
    # Pour qu'un dossier courant, renouvellement compris, tienne sur une page avec le QR comme celui de
    # l'USSD, les données courtes se regroupent : la portée suit la nature de l'activité ; la période
    # souhaitée (assez large pour « Cinq (05) ans à compter de la décision » sur une ligne) partage sa
    # ligne avec les frais (80 + 90 : « 10 000 000 FCFA » y tient) ; le numéro souhaité, court, avec
    # les numéros de rattachement (« Rattaché à », la mention du formulaire). Rien n'est omis.
    # Marge d'environ une ligne, comme DechargeUssd (vérifié sur exemples-revue/) : une page jusqu'à
    # trois pièces reçues et cinq rattachements ; au-delà, la section 5 passe entière en page 2 avec
    # le QR. Gagner de la marge (pièces sur deux colonnes, en-tête de section 5 plus bas) se déciderait
    # avec l'USSD, pour tous les types à la fois.
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'), nature_dem.lstrip('\n') + '\n', renouv.lstrip('\n') + '\n',
                        ligne(0, 'Nature de l’activité', NATURE_ET_PORTEE, gras=True),
                        ligne_paires(0, [('Période d’attribution souhaitée', PERIODE, 200, 161, False),
                                         ('Frais de dossier', frais_expr, 80, 90, True)])])
    objet_b = bande(corps, y)
    # 3. spécification de services (rubrique 4 du formulaire), à la place des sites du réseau. Le
    # numéro attribué n'y figure pas : il est saisi plus tard, à l'Étude technique.
    corps, y = empiler([section('"3. SPÉCIFICATION DE SERVICES"'),
                        ligne(0, 'Description du service d’urgence', abrege('descriptionService')),
                        ligne_paires(0, [('Numéro souhaité', SOUHAITE, 200, 50, True),
                                         ('Rattaché à', RATTACHEMENT, 72, 209, False)]),
                        ligne(0, 'Type d’exploitation', EXPLOITATION),
                        ligne(0, 'Trafic à écouler', TRAFIC),
                        ligne(0, 'Point focal', POINT_FOCAL)])
    services_b = bande(corps, y)
    assert '"4. PIÈCES JOINTES AU DOSSIER"' in b[4]
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER NUMERO COURT URGENCE N ')
    s = tete + b[0] + ident + objet_b + services_b + b[4] + confirm + queue
    finir(s, 'DechargeNumeroCourtUrgence')


# ------------------------------------------------------------------ RapportTechniqueNumeroCourtUrgence

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueNumeroCourtUrgence', '''
  RapportTechniqueNumeroCourtUrgence : rapport technique d'une demande d'attribution d'un numéro court
  de service d'urgence (DRRRS, DemandeNumeroCourtUrgence), produit par l'événement kernel du même nom
  sur « Pour Validation » de l'Étude Technique. Même mise en page que RapportTechniqueReseau :
  caractéristiques de la demande, numéro (numéro souhaité, numéro attribué par l'ARCEP : numeroAttribue,
  saisi à l'Étude technique ; numéros de rattachement), spécification de services (description du
  service d'urgence en entier, exploitation, trafic, point focal), conclusion, visas. La conclusion et
  les visas forment une seule bande : ils changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_NUMERO)
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_NUMERO, V_RATTACHEMENT, V_TRAFIC, V_POINT_FOCAL, V_NUMERO_JSON])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DEMANDE"', 10),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
        ligne(0, 'Il s’agit', PORTEE),
        ligne(0, 'Période d’attribution souhaitée', PERIODE),
    ], 10)
    # Le numéro souhaité et le numéro attribué en face l'un de l'autre, comme le code sollicité et le
    # code attribué de l'USSD : « — » tant que l'ARCEP n'a rien saisi. Sous le tableau, flottants,
    # les numéros de rattachement.
    numero, y2 = empiler([ligne(0, 'Numéro(s) de rattachement', RATTACHEMENT)], 61)
    numero = (section('"2. NUMÉRO COURT DE SERVICE D’URGENCE"', 10)
              + table(25, 'dsNumero', '$V{numeroJson}', [
                  ('Numéro souhaité', 265, col('souhaite'), 'Center', True),
                  ('Numéro attribué par l’ARCEP', 266, col('attribue'), 'Center', True),
              ], 'Boolean.TRUE')
              + numero)
    services, y3 = empiler([section('"3. SPÉCIFICATION DE SERVICES"', 10)] + lignes_services(), 10)
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER NUMERO COURT URGENCE N ')
    # La partie de longueur variable (description, rattachements) précède la conclusion : celle-ci et
    # les visas forment une seule bande Prevent, pour que les visas ne partent jamais seuls.
    assert '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"' in b[4] and 'DOSSIER TRAITÉ PAR' in signes
    s = (tete + b[0] + bande(caract, y) + bande(numero, y2) + bande(services, y3, 'Stretch')
         + accoler(b[4], signes) + queue)
    finir(s, 'RapportTechniqueNumeroCourtUrgence')


# ------------------------------------------------------------------ FicheFacturationNumeroCourtUrgence

DESIGNATION = 'Frais de dossier — attribution de numéro court de service d’urgence'


def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationNumeroCourtUrgence', f'''
  FicheFacturationNumeroCourtUrgence : fiche de facturation d'une demande d'attribution d'un numéro
  court de service d'urgence (DRRRS, DemandeNumeroCourtUrgence), produite par l'événement kernel du même
  nom sur « Pour Validation » d'« Établir l'Ordre de Recette ». Même mise en page que
  FicheFacturationReseau.
  Données : le JSON du dossier (DemandeNumeroCourtUrgenceOutputDTO), complété au besoin par le front :
    lignesFacturation[] (designation, codeNature, quantite, prixUnitaire, montant),
    montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte une ligne unique : « {DESIGNATION} »
  au montant de fraisDossier (référentiel FRAIS_DOSSIER_DRRRS, clé NUMEROCOURTURGENCE ; code nature :
  codeNatureFraisDossier). Les appels vers un numéro d'urgence sont gratuits et le formulaire n'a pas
  d'annexe tarifaire : ces frais sont la seule ligne.
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           f'''    l.put("designation", "{DESIGNATION}");''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER NUMERO COURT URGENCE N ')
    # les variables du numéro avant lignesJson (ordre d'évaluation)
    s = inserer_avant(s, '\t<variable ', CHAMPS_NCU)
    s = inserer_avant(s, '\t<variable name="lignesJson"', V_NATURE_ACTIVITE + V_NUMERO)
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    objet = cadres(b[2])
    assert '"Nature de la demande"' in objet[1]
    nature_dem = objet[1]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'), nature_dem.lstrip('\n') + '\n',
                        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE),
                        ligne(0, 'Numéro souhaité', SOUHAITE),
                        ligne(0, 'Numéro court attribué', NUMERO)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationNumeroCourtUrgence')


# ------------------------------------------------------------------ AttestationNumeroCourtUrgence

# Proposition, sur le modèle de la décision USSD, à faire valider par le métier. Elle reprend les deux
# mentions du formulaire officiel : le rappel (numéro réservé aux services d'urgence et de sécurité) et
# la gratuité (« appels gratuits pour les appelants, aucune facturation à la charge du titulaire »).
TEXTE_JURIDIQUE = ('La présente décision est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise et du plan national de numérotation. Le numéro '
                   'court attribué est réservé à l’accès au service d’urgence ou de sécurité décrit ci-dessus ; il est '
                   'personnel et ne peut être cédé. Les appels vers ce numéro sont gratuits pour les appelants, sans '
                   'aucune facturation à la charge du titulaire du numéro. Il est rattaché aux seuls numéros déclarés ; '
                   'toute modification du service ou de ces numéros requiert l’avis préalable de l’ARCEP. Un numéro non '
                   'exploité peut être retiré par l’ARCEP.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationNumeroCourtUrgence', '''
  AttestationNumeroCourtUrgence : décision d'attribution d'un numéro court de service d'urgence (DRRRS,
  DemandeNumeroCourtUrgence), mise en page comme AttestationReseau (certificat d'une page), générée par
  l'écran aux signatures (detail-numerocourturgence).
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé « 0084/ATT/NCU/ARCEP/2026 ».
  Numéro attribué : numeroAttribue (champ simple du dossier, saisi à l'Étude technique), rien d'autre ;
  le numéro souhaité n'est que la demande. Sans numéro attribué, la rubrique 3 le dit et un bandeau rouge
  sous le titre signale la décision comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : quand la description du service est
  longue, ils passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_NUMERO)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur la décision.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/ATT/NCU/ARCEP/$2"')
    s = avec_champs_et_variables(s, [V_NATURE_ACTIVITE, V_NUMERO, V_RATTACHEMENT, V_TRAFIC, V_NUMERO_JSON])
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"', '"DÉCISION D’ATTRIBUTION\\nDE NUMÉRO COURT D’URGENCE"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») sert ici à signaler une
    # décision sans numéro attribué ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})', '$V{numeroCourt} == null')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"Aucun numéro court d’urgence attribué n’est saisi sur le dossier : décision à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE LA DÉCISION"'),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Nature de l’activité', NATURE_ACTIVITE, gras=True),
        ligne(0, 'Service d’urgence', DESCRIPTION),
        ligne(0, 'Type d’exploitation', EXPLOITATION),
        ligne(0, 'Trafic à écouler', TRAFIC),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    numero = (section('"3. NUMÉRO COURT D’URGENCE ATTRIBUÉ"')
              + aucun(25, 'Aucun numéro court d’urgence attribué n’est renseigné sur le dossier.', '$V{numeroCourt} == null')
              + table(23, 'dsNumero', '$V{numeroJson}', [
                  ('Numéro court attribué', 177, col('attribue'), 'Center', True),
                  ('Numéro(s) de rattachement (long ou fixe)', 354, col('rattachement'), 'Center', False),
              ], '$V{numeroCourt} != null'))
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - ATTRIBUTION NUMERO COURT URGENCE N " + $V{numeroAutorisation} + ($V{numeroCourt} != null ? " - NUMERO " + $V{numeroCourt} : "")')
    # L'objet (avec la description du service) et le numéro, de longueur variable, précèdent le texte
    # juridique (qui renvoie au service « décrit ci-dessus ») : texte et signatures forment une seule
    # bande Prevent, pour que les signatures ne partent jamais seules en page 2. Les annexes du Réseau
    # (sites, liaisons) disparaissent.
    assert 'La présente décision' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y, 'Stretch') + bande(numero, 59, 'Stretch') + accoler(legal, signes) + queue
    finir(s, 'AttestationNumeroCourtUrgence')


if __name__ == '__main__':
    decharge()
    rapport()
    fiche()
    attestation()

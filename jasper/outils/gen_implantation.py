# Génère les quatre modèles Jasper de l'implantation de station radioélectrique à partir des
# modèles Réseau de drrrs-back/jasper, par la même méthode que gen_mmsi.py : même mise en page,
# mêmes en-têtes, signatures et QR ; les rubriques propres au réseau (nature du réseau, types,
# services, liaisons) sont remplacées par celles de DemandeImplantationOutputDTO : la station
# (station.*), son site (station.siteImplantation.*) et ses fréquences (station.frequences).
# Le site garde le tableau des sites du Réseau (sous-jeu dsSites), alimenté par une ligne unique.
#   python gen_implantation.py            -> écrit DechargeImplantation, RapportTechniqueImplantation,
#                                            FicheFacturationImplantation, AttestationImplantation
#                                            dans drrrs-back/jasper
#   python gen_implantation.py --dest D   -> les écrit dans D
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

# Repris de implantation-vocabulaire.ts (NATURES_IMPLANTATION, TYPES_STATION, TYPES_TRAFIC,
# NATURES_TRAFIC, NATURES_SUPPORT, TYPES_ANTENNE, POSITIONNEMENTS, SENS_FREQUENCE) et des
# énumérations Java du back (le trafic « AUTRE », l'antenne « AUTRE »).
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVELLE", "Nouvelle implantation"},
	{"DELOCALISATION", "Délocalisation"},
	{"MODIFICATION", "Modification"},
	{"PARTAGE_INFRASTRUCTURE", "Partage d’infrastructure"},
	{"STATION_BASE", "Station de base"},
	{"FAISCEAU_HERTZIEN", "Faisceau hertzien"},
	{"FIXE_SATELLITE", "Fixe par satellite"},
	{"RADIODIFFUSION", "Radiodiffusion"},
	{"VOIX", "Voix"},
	{"INTERNET", "Internet"},
	{"DONNEES", "Données"},
	{"NATIONAL", "national"},
	{"INTERNATIONAL", "international"},
	{"PYLONE", "Pylône"},
	{"MAT_SUR_PYLONE", "Mât sur pylône"},
	{"CHATEAU_EAU", "Château d’eau"},
	{"IMMEUBLE", "Immeuble"},
	{"PARABOLE", "Parabole"},
	{"YAGI", "Yagi"},
	{"DIPOLE", "Dipôle"},
	{"CIERGE", "Cierge"},
	{"TROMBONE", "Trombone"},
	{"EXTERIEURE", "extérieure"},
	{"INTERIEURE", "intérieure"},
	{"EMISSION", "Émission"},
	{"RECEPTION", "Réception"},
	{"AUTRE", "Autre"},
	{"COMPANY", "Société"},
	{"INDIVIDUAL", "Particulier"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''


def libelles_implantation(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du dossier d’implantation (repris de implantation-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données de la station

ST = 'station.'
SI = 'station.siteImplantation.'

# Le site est lu champ par champ : un objet JSON lu comme texte vaut « » pour la source JSON de
# Jasper (seuls les tableaux sont rendus en JSON), d'où la ligne de site recomposée plus bas.
CHAMPS_IMPLANTATION = (
    champ('natureImplantation', ST + 'natureImplantation')
    + champ('typeStation', ST + 'typeStation')
    + champ('typeTrafic', ST + 'typeTrafic')
    + champ('natureTrafic', ST + 'natureTrafic')
    + champ('natureSupport', ST + 'natureSupport')
    + champ('hauteurSupport', ST + 'hauteurSupport', 'java.lang.Double')
    + champ('hauteurTotale', ST + 'hauteurTotale', 'java.lang.Double')
    + champ('typeAntenne', ST + 'typeAntenne')
    + champ('positionnement', ST + 'positionnement')
    + champ('installateurType', ST + 'installateurType')
    + champ('installateurRaisonSociale', ST + 'installateurRaisonSociale')
    + champ('installateurIdentite', ST + 'installateurIdentite')
    + champ('siteNom', SI + 'nomSite')
    + champ('siteProvince', SI + 'province')
    + champ('siteVille', SI + 'villeQuartier')
    + champ('siteDepartement', SI + 'departementCantonVillage')
    + champ('siteLatitudeSens', SI + 'latitudeSens')
    + champ('siteLatitudeDegres', SI + 'latitudeDegres', 'java.lang.Integer')
    + champ('siteLatitudeMinutes', SI + 'latitudeMinutes', 'java.lang.Integer')
    + champ('siteLatitudeSecondes', SI + 'latitudeSecondes', 'java.lang.Double')
    + champ('siteLongitudeSens', SI + 'longitudeSens')
    + champ('siteLongitudeDegres', SI + 'longitudeDegres', 'java.lang.Integer')
    + champ('siteLongitudeMinutes', SI + 'longitudeMinutes', 'java.lang.Integer')
    + champ('siteLongitudeSecondes', SI + 'longitudeSecondes', 'java.lang.Double')
    + champ('siteAltitude', SI + 'altitude', 'java.lang.Double')
    + champ('frequences', ST + 'frequences'))

# Les contraintes du site, pour le rapport technique seulement.
CONTRAINTES = [('sensibleScolaire', 'établissement scolaire'), ('sensibleCreche', 'crèche'),
               ('sensibleSante', 'établissement de santé'), ('sensibleAutres', None),
               ('zoneClassee', 'zone classée'), ('zoneAeroportuaire', 'zone aéroportuaire'),
               ('zoneFerroviaire', 'zone ferroviaire'), ('zoneMilitaire', 'zone militaire'), ('zoneAutres', None)]
CHAMPS_CONTRAINTES = (''.join(champ(n, SI + n, 'java.lang.Boolean') for n, _ in CONTRAINTES)
                      + champ('sensibleAutresPrecision', SI + 'sensibleAutresPrecision')
                      + champ('zoneAutresPrecision', SI + 'zoneAutresPrecision')
                      + champ('pylonePresent', SI + 'pylonePresent', 'java.lang.Boolean')
                      + champ('pyloneRaisonSociale', SI + 'pyloneRaisonSociale'))

# La redevance d'implantation de l'annexe 1 (500 000 FCFA, due a la delivrance de l'autorisation).
CHAMP_REDEVANCE = champ('redevanceImplantation', 'redevanceImplantation', 'java.math.BigDecimal')

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'


def vide(expr):
    return f'({expr} == null || {expr}.trim().isEmpty())'


# La ligne du tableau des sites (sous-jeu dsSites du Réseau) : le site de la station, ou rien
# quand aucun de ses champs n'est renseigné. « ville » reprend villeQuartier.
V_SITE = variable('siteJson', f'''((java.util.function.Supplier<String>) () -> {{
  if ({vide('$F{siteNom}')} && {vide('$F{siteProvince}')} && {vide('$F{siteVille}')}
      && $F{{siteLatitudeDegres}} == null && $F{{siteLongitudeDegres}} == null && $F{{siteAltitude}} == null) {{ return "[]"; }}
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
    o.put("nomSite", {vide('$F{siteNom}')} ? null : $F{{siteNom}}.trim());
    o.put("province", {vide('$F{siteProvince}')} ? null : $F{{siteProvince}}.trim());
    o.put("ville", {vide('$F{siteVille}')} ? null : $F{{siteVille}}.trim());
    o.put("latitudeSens", $F{{siteLatitudeSens}});
    o.put("latitudeDegres", $F{{siteLatitudeDegres}});
    o.put("latitudeMinutes", $F{{siteLatitudeMinutes}});
    o.put("latitudeSecondes", $F{{siteLatitudeSecondes}});
    o.put("longitudeSens", $F{{siteLongitudeSens}});
    o.put("longitudeDegres", $F{{siteLongitudeDegres}});
    o.put("longitudeMinutes", $F{{siteLongitudeMinutes}});
    o.put("longitudeSecondes", $F{{siteLongitudeSecondes}});
    o.put("altitude", $F{{siteAltitude}});
    return om.createArrayNode().add(o).toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).get()''')

V_NB_FREQ = variable('nombreFrequences', f'''((java.util.function.Function<String, Integer>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return 0; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    return n != null && n.isArray() ? n.size() : 0;
  }} catch (Exception ex) {{ return 0; }}
}}).apply($F{{frequences}})''', 'java.lang.Integer')


def libelle(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? null : String.valueOf($P{{LIBELLES}}.getOrDefault($F{{{champ_}}}.trim(), $F{{{champ_}}}.trim()))'


def ou_tiret(expr):
    return f'((java.util.function.Function<String, String>) v -> v == null || v.trim().isEmpty() ? "—" : v).apply({expr})'


NATURE_IMPL = ou_tiret(libelle('natureImplantation'))
TYPE_STATION = ou_tiret(libelle('typeStation'))
# « Voix, trafic national » ; l'un sans l'autre s'imprime seul.
TRAFIC = ou_tiret(f'''((java.util.function.BiFunction<String, String, String>) (t, n) ->
  t == null ? (n == null ? null : "Trafic " + n) : (n == null ? t : t + ", trafic " + n))
  .apply({libelle('typeTrafic')}, {libelle('natureTrafic')})''')


def metres(champ_):
    return (f'$F{{{champ_}}} == null ? null : new java.text.DecimalFormat("0.##", '
            f'java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE)).format($F{{{champ_}}}) + " m"')


# « Pylône — hauteur du support 30 m, hauteur totale 34 m »
SUPPORT = ou_tiret(f'''((java.util.function.Function<java.util.List<String>, String>) l -> {{
  String nature = l.get(0), h = l.get(1), ht = l.get(2);
  java.util.List<String> hauteurs = new java.util.ArrayList<>();
  if (h != null) {{ hauteurs.add("hauteur du support " + h); }}
  if (ht != null) {{ hauteurs.add("hauteur totale " + ht); }}
  String suite = String.join(", ", hauteurs);
  return nature == null ? (suite.isEmpty() ? null : suite.substring(0, 1).toUpperCase() + suite.substring(1))
       : (suite.isEmpty() ? nature : nature + " — " + suite);
}}).apply(java.util.Arrays.asList({libelle('natureSupport')}, {metres('hauteurSupport')}, {metres('hauteurTotale')}))''')
# « Parabole, positionnement extérieur »
ANTENNE = ou_tiret(f'''((java.util.function.BiFunction<String, String, String>) (t, p) ->
  t == null ? (p == null ? null : "Positionnement " + p) : (p == null ? t : t + ", positionnement " + p))
  .apply({libelle('typeAntenne')}, {libelle('positionnement')})''')
INSTALLATEUR = ou_tiret('''((java.util.function.BiFunction<String, String, String>) (r, i) -> {
  String a = r == null ? "" : r.trim();
  String b = i == null ? "" : i.trim();
  return a.isEmpty() && b.isEmpty() ? null : a.isEmpty() ? b : b.isEmpty() ? a : a + " (" + b + ")";
}).apply($F{installateurRaisonSociale}, $F{installateurIdentite})''')
FREQUENCES_DECLAREES = ('$V{nombreFrequences} == 0 ? "Aucune" : $V{nombreFrequences} + " fréquence"'
                        ' + ($V{nombreFrequences} > 1 ? "s" : "")')
# Mis en forme comme les frais de dossier du Réseau (espace fine insécable remplacée).
REDEVANCE = (r'''String.format(java.util.Locale.FRANCE, "%,.0f", $F{redevanceImplantation}).replace(' ', ' ')'''
             r''' + " " + ($F{deviseFrais} == null || "XAF".equals($F{deviseFrais}) ? "FCFA" : $F{deviseFrais})'''
             r''' + ", due à la délivrance de l’autorisation"''')
SITE_RESUME = ou_tiret(f'''((java.util.function.Function<java.util.List<String>, String>) l -> {{
  java.util.List<String> lieu = new java.util.ArrayList<>();
  for (String x : l.subList(1, l.size())) {{ if (x != null && !x.trim().isEmpty()) {{ lieu.add(x.trim()); }} }}
  String nom = l.get(0) == null || l.get(0).trim().isEmpty() ? null : l.get(0).trim();
  String ou = String.join(", ", lieu);
  return nom == null ? (ou.isEmpty() ? null : ou) : (ou.isEmpty() ? nom : nom + " (" + ou + ")");
}}).apply(java.util.Arrays.asList($F{{siteNom}}, $F{{siteVille}}, $F{{siteProvince}}))''')


def contraintes_expr(groupe):
    """Les cases cochées d'un groupe (établissements sensibles ou zones), en une ligne."""
    lignes = []
    for nom, lib in CONTRAINTES:
        if (groupe == 'sensible') != nom.startswith('sensible'):
            continue
        if lib is None:
            prec = nom + 'Precision'
            lignes.append(f'if (Boolean.TRUE.equals($F{{{nom}}})) {{ l.add($F{{{prec}}} == null || $F{{{prec}}}.trim().isEmpty() ? "autre" : $F{{{prec}}}.trim()); }}')
        else:
            lignes.append(f'if (Boolean.TRUE.equals($F{{{nom}}})) {{ l.add("{lib}"); }}')
    corps = '\n  '.join(lignes)
    return f'''((java.util.function.Supplier<String>) () -> {{
  java.util.List<String> l = new java.util.ArrayList<>();
  {corps}
  return l.isEmpty() ? "Aucun signalé" : String.join(", ", l);
}}).get()'''


SENSIBLES = contraintes_expr('sensible')
ZONES = contraintes_expr('zone').replace('"Aucun signalé"', '"Aucune signalée"')
PYLONE = ('Boolean.TRUE.equals($F{pylonePresent}) ? "Oui" + ($F{pyloneRaisonSociale} == null || '
          '$F{pyloneRaisonSociale}.trim().isEmpty() ? "" : " — " + $F{pyloneRaisonSociale}.trim()) : "Non signalé"')

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_IMPLANTATION = 'Demande d’autorisation d’implantation de station radioélectrique'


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
    return re.findall(r'\n\t\t\t<frame>.*?\n\t\t\t</frame>', band, re.S)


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


# Les fréquences de la station (station.frequences[]), dans l'ordre du dossier.
DS_FREQUENCES = sous_dataset('dsFrequences', [('sens', 'sens', 'java.lang.String'),
                                              ('frequenceCentraleMhz', 'frequenceCentraleMhz', 'java.lang.Double'),
                                              ('bandeMhz', 'bandeMhz', 'java.lang.Double'),
                                              ('zoneServiceKm', 'zoneServiceKm', 'java.lang.Double'),
                                              ('parWatts', 'parWatts', 'java.lang.Double')])


def nombre(champ_, motif):
    return (f'$F{{{champ_}}} == null ? "—" : new java.text.DecimalFormat("{motif}", '
            f'java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE)).format($F{{{champ_}}})')


COLONNES_FREQUENCES = [
    ('N°', 26, '$V{REPORT_COUNT}', 'Center', False),
    # Pas de $P{LIBELLES} ici : un sous-jeu ne voit pas les paramètres du rapport.
    ('Sens', 95, '"EMISSION".equals($F{sens}) ? "Émission" : "RECEPTION".equals($F{sens}) ? "Réception"'
                 ' : $F{sens} == null || $F{sens}.trim().isEmpty() ? "—" : $F{sens}', 'Center', False),
    ('Fréquence centrale (MHz)', 110, nombre('frequenceCentraleMhz', '#,##0.###'), 'Center', True),
    ('Largeur de bande (MHz)', 100, nombre('bandeMhz', '#,##0.###'), 'Center', False),
    ('Zone de service (km)', 100, nombre('zoneServiceKm', '#,##0.##'), 'Center', False),
    ('P.A.R. (W)', 100, nombre('parWatts', '#,##0.##'), 'Center', False),
]


def bande_frequences(titre_expr):
    corps = (section(titre_expr, 10)
             + aucun(27, 'Aucune fréquence déclarée.', '$V{nombreFrequences} == 0')
             + table(25, 'dsFrequences', '$F{frequences}', COLONNES_FREQUENCES, '$V{nombreFrequences} > 0'))
    return bande(corps, 62, 'Stretch')


def bande_site(b, titre_expr):
    """La bande des sites du Réseau, alimentée par la ligne unique du site de la station."""
    b, n = re.subn(r'<textFieldExpression><!\[CDATA\["[^"]*SITES DU RÉSEAU[^"]*"[^\]]*\]\]></textFieldExpression>',
                   '<textFieldExpression><![CDATA[%s]]></textFieldExpression>' % titre_expr, b, count=1)
    assert n == 1, 'titre de la bande des sites'
    b = un(b, '$V{nombreSites} == 0', '"[]".equals($V{siteJson})')
    b = un(b, '$V{nombreSites} > 0', '!"[]".equals($V{siteJson})')
    b = un(b, '"Aucun site déclaré."', '"Aucun site d’implantation n’est renseigné."')
    b = un(b, '$F{sites} == null || $F{sites}.trim().isEmpty()', '"[]".equals($V{siteJson})')
    b = un(b, '.apply($F{sites})', '.apply($V{siteJson})')
    return b


# ------------------------------------------------------------------ communs

def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Implantation', 'Reseau'), 'name="%s"' % nom)
    if TITRE_RESEAU in s:
        s = un(s, TITRE_RESEAU, TITRE_IMPLANTATION, n=s.count(TITRE_RESEAU))
    return libelles_implantation(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsLiaisons', 'RESEAU',
                     'natureDemande', 'referenceAutorisationAnterieure',
                     'Mmsi', 'MMSI', 'Ussd', 'USSD', 'uuid="@"']:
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


# ------------------------------------------------------------------ DechargeImplantation

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeImplantation', '''
  DechargeImplantation : accusé de réception d'une demande d'autorisation d'implantation de station
  radioélectrique (DRRRS, DemandeImplantation), produit par l'événement kernel du même nom sur
  l'« Accepter » de la Numérotation. Même mise en page que DechargeReseau ; l'objet porte la nature
  de l'implantation, le type de station, le trafic et les deux postes de l'annexe 1 (frais d'étude
  de dossier, redevance d'implantation due à la délivrance), la rubrique 3 le site d'implantation
  (tableau des sites du Réseau, une ligne).
  Données : le JSON du dossier (variable Flowable « data », DemandeImplantationOutputDTO) ; la
  station se lit dans « station », son site dans « station.siteImplantation ».
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    # natureActivite (client.natureActivite) reste : la ligne « Nature d'activité » de la rubrique 1.
    s = champs_reseau_hors(s, 'natureReseau', 'natureDemande', 'referenceAutorisationAnterieure',
                           'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_IMPLANTATION + CHAMP_REDEVANCE, [V_SITE, V_NB_FREQ])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    assert '"Nature d\'activité"' in b[1]
    # 2. objet : nature de l'implantation, station, trafic, fréquences déclarées, puis les deux
    # postes de l'annexe 1 : frais d'étude de dossier (le cadre des frais du Réseau) et redevance.
    objet = cadres(b[2])
    frais = un(objet[5], '"Frais de dossier"', '"Frais d’étude de dossier"')
    corps, y = empiler([section('"2. OBJET DE LA DEMANDE"'),
                        ligne(0, 'Nature de l’implantation', NATURE_IMPL, gras=True),
                        ligne(0, 'Type de station', TYPE_STATION, gras=True),
                        ligne(0, 'Trafic', TRAFIC),
                        ligne(0, 'Fréquences déclarées', FREQUENCES_DECLAREES),
                        frais.lstrip('\n') + '\n',
                        ligne(0, 'Redevance d’implantation', REDEVANCE, gras=True,
                              print_when='$F{redevanceImplantation} != null')])
    objet_b = bande(corps, y)
    site_b = bande_site(b[3], '"3. SITE D’IMPLANTATION DE LA STATION"')
    assert '"4. PIÈCES JOINTES AU DOSSIER"' in b[4]
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER IMPLANTATION N ')
    s = tete + b[0] + b[1] + objet_b + site_b + b[4] + confirm + queue
    finir(s, 'DechargeImplantation')


# ------------------------------------------------------------------ RapportTechniqueImplantation

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueImplantation', '''
  RapportTechniqueImplantation : rapport technique d'une demande d'autorisation d'implantation de
  station radioélectrique (DRRRS, DemandeImplantation), produit par l'événement kernel du même nom
  sur « Pour Validation » de l'Étude Technique. Même mise en page que RapportTechniqueReseau :
  caractéristiques de la station (nature de l'implantation, type, trafic, support, antenne,
  installateur), site d'implantation (tableau des sites du Réseau, une ligne, et contraintes du
  site), fréquences, conclusion, visas. La conclusion et les visas forment une seule bande : ils
  changent de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_FREQUENCES)
    s = champs_reseau_hors(s, 'natureReseau', 'natureDemande', 'referenceAutorisationAnterieure', 'natureActivite',
                           'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, CHAMPS_IMPLANTATION + CHAMPS_CONTRAINTES, [V_SITE, V_NB_FREQ])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA STATION"', 10),
        ligne(0, 'Nature de l’implantation', NATURE_IMPL, gras=True),
        ligne(0, 'Type de station', TYPE_STATION, gras=True),
        ligne(0, 'Trafic', TRAFIC),
        ligne(0, 'Support', SUPPORT),
        ligne(0, 'Antenne', ANTENNE),
        ligne(0, 'Installateur', INSTALLATEUR),
    ], 10)
    site_b = bande_site(b[2], '"2. SITE D’IMPLANTATION"')
    # Les contraintes du site, sous le tableau : ce que l'étude doit avoir vérifié.
    contraintes, yc = empiler([ligne(0, 'Établissements sensibles à proximité', SENSIBLES),
                               ligne(0, 'Zones réglementées', ZONES),
                               ligne(0, 'Pylône existant à moins de 500 m', PYLONE)], 2)
    conclusion = un(b[4], '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"', '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"')
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER IMPLANTATION N ')
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = (tete + b[0] + bande(caract, y) + site_b + bande(contraintes, yc) + bande_frequences(
        '"3. FRÉQUENCES DE LA STATION (" + $V{nombreFrequences} + ")"') + accoler(conclusion, signes) + queue)
    finir(s, 'RapportTechniqueImplantation')


# ------------------------------------------------------------------ FicheFacturationImplantation

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationImplantation', '''
  FicheFacturationImplantation : fiche de facturation d'une demande d'autorisation d'implantation de
  station radioélectrique (DRRRS, DemandeImplantation), produite par l'événement kernel du même nom
  sur « Pour Validation » de l'Étude Technique. Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeImplantationOutputDTO) : lignesFacturation[] (designation,
  codeNature, quantite, prixUnitaire, montant), posées par le back à l'Étude et à l'Ordre de
  recette ; montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte les deux postes de l'annexe 1 du formulaire : « Frais
  d'étude de dossier » (fraisDossier, code nature codeNatureFraisDossier) et « Redevance
  d'implantation » (redevanceImplantation).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureDemande', 'referenceAutorisationAnterieure', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    # Sans lignesFacturation (le back les pose a l'Etude et a l'Ordre de recette), les deux
    # postes de l'annexe 1 : frais d'etude de dossier et redevance d'implantation.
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
      l.put("designation", "Frais d’étude de dossier");
      if ($F{codeNatureFraisDossier} != null) { l.put("codeNature", $F{codeNatureFraisDossier}); }
      l.put("quantite", java.math.BigDecimal.ONE);
      l.put("prixUnitaire", $F{fraisDossier});
      l.put("montant", $F{fraisDossier});
    }
    if ($F{redevanceImplantation} != null) {
      com.fasterxml.jackson.databind.node.ObjectNode r = a.addObject();
      r.put("designation", "Redevance d’implantation");
      r.put("quantite", java.math.BigDecimal.ONE);
      r.put("prixUnitaire", $F{redevanceImplantation});
      r.put("montant", $F{redevanceImplantation});
    }
    return a.toString();''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER IMPLANTATION N ')
    s = inserer_avant(s, '\t<variable ', CHAMPS_IMPLANTATION + CHAMP_REDEVANCE)
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    assert '"2. OBJET DE LA FACTURATION"' in b[2]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'),
                        ligne(0, 'Nature de l’implantation', NATURE_IMPL),
                        ligne(0, 'Type de station', TYPE_STATION),
                        ligne(0, 'Site d’implantation', SITE_RESUME)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationImplantation')


# ------------------------------------------------------------------ AttestationImplantation

TEXTE_JURIDIQUE = ('La présente autorisation est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise. Elle porte sur la station désignée ci-dessus, '
                   'implantée sur le site et exploitée sur les fréquences qui y figurent : toute modification de la station, '
                   'de ses caractéristiques techniques ou de son emplacement doit faire l’objet d’une nouvelle demande auprès '
                   'de l’ARCEP. Le titulaire veille au respect des limites d’exposition du public aux champs '
                   'électromagnétiques et des servitudes du site. La présente autorisation est personnelle : elle ne peut '
                   'être ni cédée ni transférée. Elle peut être retirée par l’ARCEP si ses conditions ne sont pas respectées.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationImplantation', '''
  AttestationImplantation : autorisation d'implantation de station radioélectrique (DRRRS,
  DemandeImplantation), mise en page comme AttestationReseau (certificat d'une page), générée par
  l'écran aux signatures.
  Numéro : station.attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé
  « 0084/AUT/IMPL/ARCEP/2026 » : l'autorisation est rangée sur la station du dossier.
  Objet (nature de l'implantation, station, trafic), station (support, antenne), site
  d'implantation (tableau des sites du Réseau, une ligne) et fréquences. Quand la conclusion de
  l'étude technique est un avis défavorable, un bandeau rouge sous le titre signale la décision
  comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : quand le dossier est long, ils
  passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_FREQUENCES)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur l’autorisation.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureDemande', 'referenceAutorisationAnterieure', 'natureActivite',
                           'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    # L'autorisation est rangée sur la station du dossier (createAttestationForImplantation).
    s = un(s, 'value="attestations[0].reference"', 'value="station.attestations[0].reference"')
    s = un(s, '<![CDATA[attestations[0].reference]]>', '<![CDATA[station.attestations[0].reference]]>')
    s = un(s, 'value="attestations[0].sysdateCreated"', 'value="station.attestations[0].sysdateCreated"')
    s = un(s, '<![CDATA[attestations[0].sysdateCreated]]>', '<![CDATA[station.attestations[0].sysdateCreated]]>')
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/AUT/IMPL/ARCEP/$2"')
    s = avec_champs_et_variables(s, CHAMPS_IMPLANTATION + champ('conclusion', 'conclusion'), [V_SITE, V_NB_FREQ])
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"',
               '"AUTORISATION D’IMPLANTATION\\nDE STATION RADIOÉLECTRIQUE"')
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
    objet, y = empiler([
        section('"2. OBJET DE L’AUTORISATION"'),
        ligne(0, 'Nature de l’implantation', NATURE_IMPL, gras=True),
        ligne(0, 'Type de station', TYPE_STATION, gras=True),
        ligne(0, 'Trafic', TRAFIC),
        ligne(0, 'Support', SUPPORT),
        ligne(0, 'Antenne', ANTENNE),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    # L'annexe des sites du Réseau devient la rubrique 3 ; l'annexe des liaisons disparaît.
    assert '"ANNEXE : SITES DU RÉSEAU"' in b[5] and 'dsLiaisons' not in b[5]
    site_b = bande_site(b[5], '"3. SITE D’IMPLANTATION DE LA STATION"')
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - AUTORISATION IMPLANTATION N " + $V{numeroAutorisation}')
    # L'objet, le site et les fréquences, de longueur variable, précèdent le texte juridique (qui
    # renvoie à la « station désignée ci-dessus ») : texte et signatures forment une seule bande
    # Prevent, pour que les signatures ne partent jamais seules en page 2.
    assert 'La présente autorisation' in legal and '"Fait à : "' in signes
    s = (tete + titre + b[1] + bande(objet, y) + site_b
         + bande_frequences('"4. FRÉQUENCES AUTORISÉES (" + $V{nombreFrequences} + ")"')
         + accoler(legal, signes) + queue)
    finir(s, 'AttestationImplantation')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

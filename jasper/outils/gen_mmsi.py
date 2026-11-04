# Génère les quatre modèles Jasper MMSI à partir des modèles Réseau de drrrs-back/jasper, par la
# même méthode que gen_ussd.py : même mise en page, mêmes en-têtes, signatures et QR ; les
# rubriques propres au réseau (nature du réseau, types, services, sites, liaisons) sont remplacées
# par celles du formulaire officiel MMSI (rubrique 3 : catégorie de station A à D et cases cochées)
# et par les champs réels de DemandeMmsiOutputDTO (nomMobile, immatriculationMobile, mmsiAttribue).
#   python gen_mmsi.py            -> écrit DechargeMmsi, RapportTechniqueMmsi,
#                                    FicheFacturationMmsi, AttestationMmsi dans drrrs-back/jasper
#   python gen_mmsi.py --dest D   -> les écrit dans D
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

# Repris de mmsi-vocabulaire.ts (NATURES_DEMANDE, CATEGORIES_STATION, BESOINS_MMSI).
LIBELLES = '''java.util.stream.Stream.of(new String[][] {
	{"NOUVEAU", "Nouvelle"},
	{"MODIFICATION", "Modification"},
	{"RENOUVELLEMENT", "Renouvellement d’autorisation"},
	{"NAVIRE", "A — Stations de navire"},
	{"COTIERE", "B — Stations côtières"},
	{"AERONEF", "C — Aéronefs (identités du service mobile maritime)"},
	{"AIDE_NAVIGATION", "D — Aides à la navigation équipées d’AIS"},
	{"NAVIRE_BESOINS_LOCAUX", "Navire de mer — besoins locaux"},
	{"NAVIRE_BESOINS_REGIONAUX", "Navire de mer — besoins régionaux"},
	{"NAVIRE_BESOINS_MONDIAUX", "Navire de mer — besoins mondiaux"},
	{"NAVIRE_APPEL_GROUPE", "Appel simultané d’un groupe de navires"},
	{"COTIERE_RADIOCOMMUNICATION", "Station de radiocommunications côtière"},
	{"COTIERE_PORTUAIRE", "Station de radiocommunications portuaire"},
	{"COTIERE_PILOTAGE", "Station de pilotage"},
	{"COTIERE_APPEL_GROUPE", "Appel simultané d’un groupe de stations côtières"},
	{"COTIERE_APPEL_GROUPE_ADMINISTRATION", "Appel d’un groupe de stations côtières de l’administration"},
	{"AERONEF_VOILURE_FIXE", "Aéronef à voilure fixe"},
	{"AERONEF_HELICOPTERE", "Hélicoptère"},
	{"AERONEF_IDENTITE_GROUPE", "Identité de groupe d’aéronefs"},
	{"AERONEF_IDENTITE_GROUPE_ADMINISTRATION", "Identité de groupe d’aéronefs de l’administration"},
	{"ATON_PHYSIQUE_AIS", "Station AtoN physique équipée d’AIS"},
	{"ATON_VIRTUELLE_AIS", "Station AtoN virtuelle équipée d’AIS"},
	{"ATIS", "ATIS — identification automatique d’émetteur"}
}).collect(java.util.stream.Collectors.toMap(e -> e[0], e -> e[1]))'''

# L'ordre des cases sur le formulaire (et de l'énumération TypeBesoinMmsi) : les besoins
# s'impriment dans cet ordre, quel que soit l'ordre de saisie ; une valeur inconnue va en fin.
ORDRE_BESOINS = ['NAVIRE_BESOINS_LOCAUX', 'NAVIRE_BESOINS_REGIONAUX', 'NAVIRE_BESOINS_MONDIAUX', 'NAVIRE_APPEL_GROUPE',
                 'COTIERE_RADIOCOMMUNICATION', 'COTIERE_PORTUAIRE', 'COTIERE_PILOTAGE', 'COTIERE_APPEL_GROUPE',
                 'COTIERE_APPEL_GROUPE_ADMINISTRATION', 'AERONEF_VOILURE_FIXE', 'AERONEF_HELICOPTERE',
                 'AERONEF_IDENTITE_GROUPE', 'AERONEF_IDENTITE_GROUPE_ADMINISTRATION', 'ATON_PHYSIQUE_AIS',
                 'ATON_VIRTUELLE_AIS', 'ATIS']
assert all(('"%s"' % b) in LIBELLES for b in ORDRE_BESOINS)


def libelles_mmsi(s):
    i = s.index('<parameter name="LIBELLES"')
    j = s.index('</parameter>', i)
    bloc = s[i:j]
    k = bloc.index('<defaultValueExpression><![CDATA[') + len('<defaultValueExpression><![CDATA[')
    m = bloc.index(']]></defaultValueExpression>')
    bloc = bloc[:k] + LIBELLES + bloc[m:]
    bloc = re.sub(r'<parameterDescription><!\[CDATA\[.*?\]\]></parameterDescription>',
                  '<parameterDescription><![CDATA[Libellés des énumérations du service mmsi (repris de mmsi-vocabulaire.ts côté front).]]></parameterDescription>',
                  bloc, count=1)
    return s[:i] + bloc + s[j:]


# ------------------------------------------------------------------ données MMSI

CHAMPS_MMSI = (champ('categorie', 'categorie')
               + champ('nomMobile', 'nomMobile')
               + champ('immatriculationMobile', 'immatriculationMobile')
               + champ('mmsiAttribue', 'mmsiAttribue')
               + champ('besoins', 'besoins'))

JN = 'com.fasterxml.jackson.databind.JsonNode'
OM = 'com.fasterxml.jackson.databind.ObjectMapper'

V_CATEGORIE = variable('categorieLibelle', '''$F{categorie} == null || $F{categorie}.trim().isEmpty() ? null
: String.valueOf($P{LIBELLES}.getOrDefault($F{categorie}.trim(), $F{categorie}.trim()))''')

# Les cases cochées (besoins[].besoin), une par ligne : dans l'ordre du formulaire, sans doublon ;
# une entrée vide, nulle ou qui n'est pas un texte est ignorée ; une valeur inconnue s'imprime
# telle quelle, en fin de liste.
V_BESOINS = variable('besoinsListe', f'''((java.util.function.Function<String, String>) t -> {{
  if (t == null || t.trim().isEmpty()) {{ return ""; }}
  try {{
    {JN} n = new {OM}().readTree(t);
    if (n == null || !n.isArray()) {{ return ""; }}
    java.util.List<String> ordre = java.util.Arrays.asList({", ".join('"%s"' % b for b in ORDRE_BESOINS)});
    java.util.List<String> l = new java.util.ArrayList<>();
    for ({JN} e : n) {{
      {JN} b = e != null && e.isObject() ? e.get("besoin") : e;
      if (b == null || !b.isTextual()) {{ continue; }}
      String v = b.asText().trim();
      if (!v.isEmpty() && !l.contains(v)) {{ l.add(v); }}
    }}
    l.sort(java.util.Comparator.<String>comparingInt(v -> ordre.indexOf(v) < 0 ? Integer.MAX_VALUE : ordre.indexOf(v)));
    java.util.List<String> lignes = new java.util.ArrayList<>();
    for (String v : l) {{ lignes.add("•  " + String.valueOf($P{{LIBELLES}}.getOrDefault(v, v))); }}
    return String.join("\\n", lignes);
  }} catch (Exception ex) {{ return ""; }}
}}).apply($F{{besoins}})''')

# Le MMSI attribué par l'ARCEP (champ simple, saisi à l'Étude technique) : une valeur vide ou
# faite de blancs vaut « non attribué ». Rien n'est déduit d'un autre champ.
V_MMSI = variable('mmsi', '$F{mmsiAttribue} == null || $F{mmsiAttribue}.trim().isEmpty() ? null : $F{mmsiAttribue}.trim()')

# Une ligne pour les tableaux du rapport et de la décision (même composant que les codes USSD).
V_STATION = variable('stationJson', f'''((java.util.function.Supplier<String>) () -> {{
  try {{
    {OM} om = new {OM}();
    com.fasterxml.jackson.databind.node.ObjectNode o = om.createObjectNode();
    o.put("mmsi", $V{{mmsi}});
    o.put("nom", $F{{nomMobile}} == null || $F{{nomMobile}}.trim().isEmpty() ? null : $F{{nomMobile}}.trim());
    o.put("immatriculation", $F{{immatriculationMobile}} == null || $F{{immatriculationMobile}}.trim().isEmpty() ? null : $F{{immatriculationMobile}}.trim());
    return om.createArrayNode().add(o).toString();
  }} catch (Exception ex) {{ return "[]"; }}
}}).get()''')


def texte(champ_):
    return f'$F{{{champ_}}} == null || $F{{{champ_}}}.trim().isEmpty() ? "—" : $F{{{champ_}}}.trim()'


NATURE_DEMANDE = '''($F{natureDemande} == null ? "—" : (String) $P{LIBELLES}.getOrDefault($F{natureDemande}, $F{natureDemande}))
+ ("RENOUVELLEMENT".equals($F{natureDemande}) && $F{referenceAutorisationAnterieure} != null && !$F{referenceAutorisationAnterieure}.trim().isEmpty() ? " (autorisation échue : " + $F{referenceAutorisationAnterieure}.trim() + ")" : "")'''
CATEGORIE = '$V{categorieLibelle} == null ? "—" : $V{categorieLibelle}'
BESOINS = '$V{besoinsListe} == null || $V{besoinsListe}.isEmpty() ? "—" : $V{besoinsListe}'
# Le libellé de la ligne suit les deux questions du bloc coché (a. et b. du formulaire).
LIBELLE_BESOINS = '''"NAVIRE".equals($F{categorie}) ? "Besoins de communications et types d’appels"
: "COTIERE".equals($F{categorie}) || "AERONEF".equals($F{categorie}) ? "Types de stations et types d’appels"
: "AIDE_NAVIGATION".equals($F{categorie}) ? "Type(s) de station" : "Besoin(s) coché(s)"'''
MMSI = '$V{mmsi} == null ? "—" : $V{mmsi}'
MOBILE = '''((java.util.function.BiFunction<String, String, String>) (n, i) -> {
  String a = n == null ? "" : n.trim();
  String b = i == null ? "" : i.trim();
  return a.isEmpty() && b.isEmpty() ? "—" : a.isEmpty() ? b : b.isEmpty() ? a : a + " (" + b + ")";
}).apply($F{nomMobile}, $F{immatriculationMobile})'''

TITRE_RESEAU = 'Demande d’autorisation d’établissement et d’exploitation d’un réseau de communications électroniques'
TITRE_MMSI = 'Demande de numéro d’identification du service mobile maritime (MMSI)'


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


def ligne(y, libelle, valeur, gras=False, print_when=None):
    return ligne_x(y, '"%s"' % libelle, valeur, gras, print_when)


def ligne_x(y, libelle_expr, valeur, gras=False, print_when=None):
    """Comme ligne(), avec un libellé calculé (expression Java)."""
    return _cadre(y, _libelle(0, 200, libelle_expr) + _valeur(200, 331, valeur, gras), print_when)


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


DS_STATION = sous_dataset('dsStation', [('mmsi', 'mmsi', 'java.lang.String'),
                                        ('nom', 'nom', 'java.lang.String'),
                                        ('immatriculation', 'immatriculation', 'java.lang.String')])
COL_NOM = '$F{nom} != null ? $F{nom} : "—"'
COL_IMMAT = '$F{immatriculation} != null ? $F{immatriculation} : "—"'
COL_MMSI = '$F{mmsi} != null ? $F{mmsi} : "—"'


# ------------------------------------------------------------------ bandes MMSI communes

def lignes_station():
    """Rubrique 3 du formulaire : catégorie (bloc A à D), cases cochées dans le bloc, et le mobile
    (nom et immatriculation : absents des rubriques, ajoutés au dossier pour savoir à quoi le MMSI
    est attribué). Le mobile tient sur une ligne pleine largeur, comme sur la fiche : le nom d'une
    station côtière peut faire une centaine de caractères."""
    return [ligne(0, 'Catégorie de station', CATEGORIE, gras=True),
            ligne_x(0, LIBELLE_BESOINS, BESOINS),
            ligne(0, 'Mobile (nom et immatriculation)', MOBILE, gras=True)]


def commun(s, nom, commentaire):
    s = re.sub(r'<!--.*?-->', '<!--\n' + commentaire.rstrip() + '\n-->', s, count=1, flags=re.S)
    s = un(s, 'name="%s"' % nom.replace('Mmsi', 'Reseau'), 'name="%s"' % nom)
    s = un(s, TITRE_RESEAU, TITRE_MMSI, n=s.count(TITRE_RESEAU))
    return libelles_mmsi(s)


def finir(s, nom):
    compteur = iter(range(10 ** 6))
    s = re.sub(r'uuid="[^"]*"', lambda m: 'uuid="%s"' % uuid.uuid5(uuid.NAMESPACE_URL, 'arcep/drrrs/%s/%d' % (nom, next(compteur))), s)
    for interdit in ['natureReseau', 'typesReseau', 'typesLibelle', 'servicesLibelle', '$F{sites}', '$F{liaisons}',
                     'nombreSites', 'nombreLiaisons', 'nomsSites', 'NOMS_SITES', 'dsSites', 'dsLiaisons', 'RESEAU',
                     'Ussd', 'USSD', 'ussd', 'uuid="@"']:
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


def avec_champs_et_variables(s, variables):
    s = inserer_avant(s, '\t<variable ', CHAMPS_MMSI)
    return inserer_avant(s, '\t<title>', ''.join(variables))


# ------------------------------------------------------------------ DechargeMmsi

def decharge():
    s = commun(lire('DechargeReseau'), 'DechargeMmsi', '''
  DechargeMmsi : accusé de réception d'une demande de numéro d'identification du service mobile
  maritime (MMSI) pour station radioélectrique (DRRRS, DemandeMmsi), produit par l'événement kernel
  du même nom sur l'« Accepter » de la Numérotation. Même mise en page que DechargeReseau ; la
  rubrique 3 est celle du formulaire officiel MMSI : catégorie de station (A à D), cases cochées
  dans le bloc de la catégorie, et le mobile concerné (nom, immatriculation).
  Données : le JSON du dossier (variable Flowable « data », DemandeMmsiOutputDTO).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'subDataset', 'dsSites')
    # natureActivite (client.natureActivite) reste : la ligne « Nature d'activité » de la rubrique 1.
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_CATEGORIE, V_BESOINS])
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
    # 3. caractéristiques de la station (rubrique 3 du formulaire), à la place des sites du réseau.
    corps, y = empiler([section('"3. CARACTÉRISTIQUES DE LA STATION"')] + lignes_station())
    station_b = bande(corps, y)
    assert '"4. PIÈCES JOINTES AU DOSSIER"' in b[4]
    confirm = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER MMSI N ')
    s = tete + b[0] + b[1] + objet_b + station_b + b[4] + confirm + queue
    finir(s, 'DechargeMmsi')


# ------------------------------------------------------------------ RapportTechniqueMmsi

def rapport():
    s = commun(lire('RapportTechniqueReseau'), 'RapportTechniqueMmsi', '''
  RapportTechniqueMmsi : rapport technique d'une demande de numéro MMSI (DRRRS, DemandeMmsi),
  produit par l'événement kernel du même nom sur « Pour Validation » de l'Étude Technique. Même
  mise en page que RapportTechniqueReseau : caractéristiques de la demande (nature, catégorie de
  station, cases cochées), station et MMSI attribué par l'ARCEP (mmsiAttribue, saisi à l'Étude
  technique), conclusion, visas. La conclusion et les visas forment une seule bande : ils changent
  de page ensemble.
  La conclusion est lue dans « conclusion » (champ du dossier), sinon « rapportTechnique.conclusion ».
  Signatures facultatives (base64) : signatureAgentTechnique, signatureDirecteurDrrrs.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_STATION)
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = avec_champs_et_variables(s, [V_CATEGORIE, V_BESOINS, V_MMSI, V_STATION])
    tete, b, queue = bandes(s)
    assert len(b) == 6, len(b)
    caract, y = empiler([
        section('"1. CARACTÉRISTIQUES DE LA DEMANDE"', 10),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Catégorie de station', CATEGORIE, gras=True),
        ligne_x(0, LIBELLE_BESOINS, BESOINS),
    ], 10)
    # Le mobile et le MMSI attribué, en face l'un de l'autre, comme le code sollicité et le code
    # attribué de l'USSD : « — » tant que l'ARCEP n'a rien saisi.
    station = (section('"2. STATION ET NUMÉRO MMSI"', 10)
               + table(25, 'dsStation', '$V{stationJson}', [
                   ('Nom du mobile', 190, COL_NOM, 'Center', False),
                   ('Immatriculation', 150, COL_IMMAT, 'Center', False),
                   ('MMSI attribué par l’ARCEP', 191, COL_MMSI, 'Center', True),
               ], 'Boolean.TRUE'))
    conclusion = un(b[4], '"4. CONCLUSION DE L’ÉTUDE TECHNIQUE"', '"3. CONCLUSION DE L’ÉTUDE TECHNIQUE"')
    signes = un(b[5], 'DOSSIER RESEAU N ', 'DOSSIER MMSI N ')
    # La conclusion et les visas forment une seule bande Prevent : les visas ne partent jamais seuls.
    assert 'DOSSIER TRAITÉ PAR' in signes
    s = tete + b[0] + bande(caract, y) + bande(station, 62, 'Stretch') + accoler(conclusion, signes) + queue
    finir(s, 'RapportTechniqueMmsi')


# ------------------------------------------------------------------ FicheFacturationMmsi

def fiche():
    s = commun(lire('FicheFacturationReseau'), 'FicheFacturationMmsi', '''
  FicheFacturationMmsi : fiche de facturation d'une demande de numéro MMSI (DRRRS, DemandeMmsi),
  produite par l'événement kernel du même nom sur « Pour Validation » d'« Établir l'Ordre de
  Recette ». Même mise en page que FicheFacturationReseau.
  Données : le JSON du dossier (DemandeMmsiOutputDTO), complété au besoin par le front :
    lignesFacturation[] (designation, codeNature, quantite, prixUnitaire, montant),
    montantEnLettres, agentComptable, signatureAgentComptable, signatureDirecteurDrrrs.
  Sans lignesFacturation, la fiche porte une ligne unique : « Frais de dossier — attribution de
  numéro MMSI » au montant de fraisDossier (code nature : codeNatureFraisDossier).
  Ressources à joindre au modèle dans le kernel (Paramétrage Jasper), mêmes fichiers que l'ASI :
  arcepLogo, RGUTJ, logo-arcep-1.''')
    s = champs_reseau_hors(s, 'natureReseau', 'typesReseau', 'sites')
    for v in ['typesLibelle', 'nombreSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '''    String nature = $F{natureReseau} == null ? null : String.valueOf($P{LIBELLES}.getOrDefault($F{natureReseau}, $F{natureReseau}));
    l.put("designation", "Frais de dossier" + (nature != null ? " — " + nature.toLowerCase(java.util.Locale.FRENCH) : ""));''',
           '''    l.put("designation", "Frais de dossier — attribution de numéro MMSI");''')
    s = un(s, 'DOSSIER RESEAU N ', 'DOSSIER MMSI N ')
    s = inserer_avant(s, '\t<variable ', CHAMPS_MMSI)
    s = inserer_avant(s, '\t<variable name="lignesJson"', V_CATEGORIE + V_MMSI)
    tete, b, queue = bandes(s)
    assert len(b) == 5, len(b)
    objet = cadres(b[2])
    assert '"Nature de la demande"' in objet[1]
    nature_dem = objet[1]
    corps, y = empiler([section('"2. OBJET DE LA FACTURATION"'), nature_dem.lstrip('\n') + '\n',
                        ligne(0, 'Catégorie de station', CATEGORIE),
                        ligne(0, 'Mobile (nom et immatriculation)', MOBILE),
                        ligne(0, 'Numéro MMSI attribué', MMSI)])
    s = tete + b[0] + b[1] + bande(corps, y) + b[3] + b[4] + queue
    finir(s, 'FicheFacturationMmsi')


# ------------------------------------------------------------------ AttestationMmsi

TEXTE_JURIDIQUE = ('La présente décision est délivrée en application de la loi n°026/2018 portant réglementation des '
                   'communications électroniques en République gabonaise, du plan national de numérotation et de la '
                   'Recommandation UIT-R M.585 (assignation et utilisation des identités dans le service mobile maritime). '
                   'Le numéro MMSI attribué est propre à la station désignée ci-dessus : il ne peut être ni cédé ni '
                   'utilisé pour une autre station. Tout changement de propriétaire, de nom ou de pavillon, ainsi que la '
                   'mise hors service définitive de la station, doit être déclaré à l’ARCEP. Un numéro non exploité '
                   'conformément à la présente décision peut être retiré par l’ARCEP.')


def attestation():
    s = commun(lire('AttestationReseau'), 'AttestationMmsi', '''
  AttestationMmsi : décision d'attribution de numéro MMSI (DRRRS, DemandeMmsi), mise en page comme
  AttestationReseau (certificat d'une page), générée par l'écran aux signatures.
  Numéro : attestations[0].reference (séquence kernel « 0084-28-09-2026 ») imprimé « 0084/ATT/MMSI/ARCEP/2026 ».
  Numéro MMSI attribué : mmsiAttribue (champ simple du dossier, saisi à l'Étude technique), rien
  d'autre. Sans MMSI attribué, la rubrique 3 le dit et un bandeau rouge sous le titre signale la
  décision comme à ne pas signer.
  Le texte juridique et les signatures forment une seule bande : quand le dossier est long, ils
  passent ensemble en page 2, avec le QR code.
  Signatures facultatives (base64) : signaturePresidence (à défaut signatureDirecteurCommerce)
  et signatureSecretaireExecutif.
  Paramètres facultatifs : DATE_SIGNATURE, DUREE_VALIDITE, FUSEAU_HORAIRE, LIBELLES.
  Ressources à joindre au modèle dans le kernel : arcepLogo, RGUTJ, logo-arcep-1.''')
    s = retirer(s, 'parameter', 'NOMS_SITES')
    s = retirer(s, 'subDataset', 'dsSites')
    s = retirer(s, 'subDataset', 'dsLiaisons')
    s = inserer_avant(s, '\t<parameter ', DS_STATION)
    s = inserer_avant(s, '\t<queryString', '''	<parameter name="DUREE_VALIDITE" class="java.lang.String" isForPrompting="false">
		<parameterDescription><![CDATA[Durée de validité imprimée sur la décision.]]></parameterDescription>
		<defaultValueExpression><![CDATA["Cinq (05) ans renouvelable, à compter de la date de signature"]]></defaultValueExpression>
	</parameter>
''')
    s = champs_reseau_hors(s, 'natureReseau', 'natureActivite', 'typesReseau', 'services', 'sites', 'liaisons')
    for v in ['typesLibelle', 'servicesLibelle', 'nombreSites', 'nombreLiaisons', 'nomsSites']:
        s = retirer(s, 'variable', v)
    s = un(s, '"$1/AUT/RP/ARCEP/$2"', '"$1/ATT/MMSI/ARCEP/$2"')
    s = avec_champs_et_variables(s, [V_CATEGORIE, V_BESOINS, V_MMSI, V_STATION])
    tete, b, queue = bandes(s)
    assert len(b) == 7, len(b)
    titre = un(b[0], '"AUTORISATION D’ÉTABLISSEMENT ET D’EXPLOITATION\\nD’UN RÉSEAU PRIVÉ"', '"DÉCISION D’ATTRIBUTION\\nDE NUMÉRO MMSI"')
    avert = re.search(r'\t\t\t<textField textAdjust="StretchHeight">\n\t\t\t\t<reportElement positionType="Float" mode="Opaque" x="60" y="78".*?</textField>\n', titre, re.S)
    avert = avert.group(0)
    # Le bandeau rouge du Réseau (« Modèle réservé aux réseaux privés ») sert ici à signaler une
    # décision sans MMSI attribué ; il ne prend pas de place quand il ne s'imprime pas.
    bandeau = un(avert, '$F{natureReseau} != null && !"PRIVE".equals($F{natureReseau})', '$V{mmsi} == null')
    bandeau = un(bandeau, 'backcolor="#FDECEA" uuid=', 'backcolor="#FDECEA" isRemoveLineWhenBlank="true" uuid=')
    bandeau = un(bandeau, '"Modèle réservé aux réseaux privés : ce dossier porte sur un réseau ouvert au public."',
                 '"Aucun numéro MMSI attribué n’est saisi sur le dossier : décision à ne pas signer en l’état."')
    titre = titre.replace(avert, bandeau)
    objet, y = empiler([
        section('"2. OBJET DE LA DÉCISION"'),
        ligne(0, 'Nature de la demande', NATURE_DEMANDE),
        ligne(0, 'Catégorie de station', CATEGORIE, gras=True),
        ligne_x(0, LIBELLE_BESOINS, BESOINS),
        ligne(0, 'Durée de validité', '$P{DUREE_VALIDITE}'),
    ])
    numero = (section('"3. NUMÉRO MMSI ATTRIBUÉ"')
              + aucun(25, 'Aucun numéro MMSI attribué n’est renseigné sur le dossier.', '$V{mmsi} == null')
              + table(23, 'dsStation', '$V{stationJson}', [
                  ('Numéro MMSI attribué', 177, COL_MMSI, 'Center', True),
                  ('Nom du mobile', 177, COL_NOM, 'Center', False),
                  ('Immatriculation', 177, COL_IMMAT, 'Center', False),
              ], '$V{mmsi} != null'))
    legal = b[3]
    m = re.search(r'<textFieldExpression><!\[CDATA\["La présente autorisation.*?"\]\]></textFieldExpression>', legal, re.S)
    legal = legal.replace(m.group(0), '<textFieldExpression><![CDATA["%s"]]></textFieldExpression>' % TEXTE_JURIDIQUE)
    signes = un(b[4], '"ARCEP - AUTORISATION RESEAU PRIVE N " + $V{numeroAutorisation}',
                '"ARCEP - ATTRIBUTION NUMERO MMSI N " + $V{numeroAutorisation} + ($V{mmsi} != null ? " - MMSI " + $V{mmsi} : "")')
    # L'objet et le numéro, de longueur variable, précèdent le texte juridique (qui renvoie à la
    # « station désignée ci-dessus ») : texte et signatures forment une seule bande Prevent, pour
    # que les signatures ne partent jamais seules en page 2. Les annexes du Réseau (sites,
    # liaisons) disparaissent.
    assert 'La présente décision' in legal and '"Fait à : "' in signes
    s = tete + titre + b[1] + bande(objet, y) + bande(numero, 59, 'Stretch') + accoler(legal, signes) + queue
    finir(s, 'AttestationMmsi')


if __name__ == '__main__':
    os.makedirs(DEST, exist_ok=True)
    decharge()
    rapport()
    fiche()
    attestation()

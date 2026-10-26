/*
 * Configuration du kernel ARCEP-DEV pour les cinq types DRRRS refaits sur le Reseau
 * (Implantation, Installateurs, Aeronef, Navire, Declaratif) et pour les modeles du
 * registre de numerotation (USSD, PQ). Voir kernel/A-FAIRE.md pour l'ordre de la seance.
 *
 * A executer dans la page http://localhost.picosoft.biz:4200 une fois connecte en
 * chef.centre : le jeton est lu dans le cookie `token`, comme le font les ecrans
 * d'administration. Les fichiers .jrxml sont lus sur http://127.0.0.1:8765/jasper/,
 * servis par kernel/servir.py. Chargement, dans la console de la page :
 *
 *   (0, eval)(await (await fetch('http://127.0.0.1:8765/kernel/configuration.js')).text())
 *
 * puis, dans l'ordre :
 *
 *   await kcfg.inventaire()                 LECTURE SEULE : ce qui existe, ce qui manque
 *   await kcfg.classes({ simuler: true })   puis sans simuler : classes ACL, sequences,
 *                                           evenements, modele de classement CMIS
 *   await kcfg.modeles({ simuler: true })   les 25 modeles Jasper et leurs trois images
 *   await kcfg.liens({ simuler: true })     evenements -> modeles (documents, notifications)
 *   await kcfg.referentiel({ simuler: true })   les montants des annexes (31 parametres)
 *   await kcfg.codesComptables({ REDEVANCE_NAVIRE: '...' }, { simuler: true })
 *   await kcfg.roles({ simuler: true })     roles des cinq types, aux groupes qui ont ceux du Reseau
 *   await kcfg.verifier()                   LECTURE SEULE : relit tout, liste les ecarts
 *
 * Chaque etape d'ecriture ne cree que ce qui manque et s'arrete a la premiere reponse en
 * erreur, qu'elle rapporte. Le kernel refusant de modifier ou de supprimer un modele
 * Jasper, un modele existant n'est jamais reecrit : `verifier` signale seulement un code
 * different du fichier local.
 *
 * Methode reprise de la configuration de la Numerotation (05/10 et 16/10/2026) : clonage
 * de la classe Reseau (45), creation des modeles par jrxmlTemplateExecuteUpdating, images
 * par create-file, liens par PUT ref-event-types, roles par role-mappings.
 */
(function () {
  'use strict';

  var K = 'https://arcep-dev.picosoft.biz/mskernel/api/';
  var R = 'https://arcep-dev.picosoft.biz/referentiel/api/';
  var F = 'http://127.0.0.1:8765/jasper/';

  /** Client Keycloak des roles de l'application (kernelClient). */
  var CLIENT_KC = '877b2935-a021-4a92-8797-138f0a8590f6';
  /** La classe ACL DemandeReseau : le modele des cinq classes, comme pour la Numerotation. */
  var CLASSE_RESEAU = 45;
  /** Le modele DechargeReseau : ses trois images sont recopiees sur chaque nouveau modele. */
  var MODELE_IMAGES = 33;
  var IMAGES = ['arcepLogo', 'RGUTJ', 'logo-arcep-1'];
  /** Le modele de classement CMIS de la classe Reseau. */
  var CMIS_RESEAU = 14;
  var PAQUET = 'picosoft.biz.arcep.domain.';

  /**
   * Les cinq types. Les sequences ont au plus 20 caracteres (limite du kernel) ; leur
   * format est celui de seq_demande_reseau.
   */
  var TYPES = [
    { X: 'Implantation', pkg: 'implantation', seq: 'seq_demande_implant', role: 'implantation',
      menu: 'can_access_menu_drrrs_etablissementradio', section: 'can_access_section_menu_drrrs_reseauinfra',
      lib: 'Implantation de station' },
    { X: 'Installateur', pkg: 'installateur', seq: 'seq_demande_install', role: 'installateur',
      menu: 'can_access_menu_drrrs_installateur', section: 'can_access_section_menu_drrrs_reseauinfra',
      lib: 'Installateurs et distributeurs' },
    { X: 'Aeronef', pkg: 'aeronef', seq: 'seq_demande_aeronef', role: 'aeronef',
      menu: 'can_access_menu_drrrs_aeronef', section: 'can_access_section_menu_drrrs_frequences',
      lib: 'Station a bord d’un aéronef' },
    { X: 'Navire', pkg: 'navire', seq: 'seq_demande_navire', role: 'navire',
      menu: 'can_access_menu_drrrs_navire', section: 'can_access_section_menu_drrrs_frequences',
      lib: 'Station a bord d’un navire' },
    { X: 'Declaratif', pkg: 'declaratif', seq: 'seq_demande_declar', role: 'declaratif',
      menu: 'can_access_menu_drrrs_sva', section: 'can_access_section_menu_drrrs_frequences',
      lib: 'Déclaration d’activités' }
  ];

  /** Les evenements que le clonage copie de la classe Reseau, et leur nom pour le type. */
  function renommage(X) {
    return {
      DepotReseauNotif: 'Depot' + X + 'Notif',
      NumeriserReseauNotif: 'Numeriser' + X + 'Notif',
      DechargeReseau: 'Decharge' + X,
      RapportTechniqueReseau: 'RapportTechnique' + X,
      FicheFacturationReseau: 'FicheFacturation' + X,
      OrdreRecetteReseau: 'OrdreRecette' + X
    };
  }

  /**
   * Les treize evenements qu'appelle process<X> (createEvent._execute) ou le kernel
   * (assignation), avec leur evenement source dans la classe Reseau et ce qu'ils
   * produisent : un document (modele) ou une notification (liens copies de la source).
   */
  function evenementsAttendus(X) {
    var generiques = ['OrientationDossierNotif', 'EducationDossierNotif', 'ValidationDossierNotif',
      'ComptabilisationDossierNotif', 'SignatureDossierNotif', 'SignaturePresidenceNotif',
      'AssignementEmployeeNotif'];
    var liste = [
      { nom: 'Depot' + X + 'Notif', source: 'DepotReseauNotif', notification: true },
      { nom: 'Numeriser' + X + 'Notif', source: 'NumeriserReseauNotif', notification: true }
    ];
    generiques.forEach(function (n) { liste.push({ nom: n, source: n, notification: true }); });
    liste.push({ nom: 'Decharge' + X, source: 'DechargeReseau', modele: 'Decharge' + X });
    liste.push({ nom: 'RapportTechnique' + X, source: 'RapportTechniqueReseau', modele: 'RapportTechnique' + X });
    liste.push({ nom: 'FicheFacturation' + X, source: 'FicheFacturationReseau', modele: 'FicheFacturation' + X });
    liste.push({ nom: 'OrdreRecette' + X, source: 'OrdreRecetteReseau', modele: 'OrdreRecetteDrrrsTousTypes' });
    return liste;
  }

  /**
   * Les 25 modeles : nom au kernel, fichier de drrrs-back/jasper, commentaire. Cinq portent
   * un nom different de leur fichier : le kernel ne sait pas mettre a jour un modele, la
   * nouvelle version y entre sous un nouveau nom (voir jasper/README.md).
   */
  var DOCUMENTS = [
    ['Decharge', 'Décharge'], ['RapportTechnique', 'Rapport technique'],
    ['FicheFacturation', 'Fiche de facturation'], ['Attestation', 'Autorisation']
  ];
  var MODELES = [];
  TYPES.forEach(function (t) {
    DOCUMENTS.forEach(function (d) {
      var commentaire = d[1] + ' — ' + t.lib;
      if (t.X === 'Declaratif' && d[0] === 'Attestation') {
        commentaire = 'Certificat d’enregistrement — ' + t.lib;
      }
      MODELES.push({ nom: d[0] + t.X, fichier: d[0] + t.X + '.jrxml', commentaire: commentaire });
    });
  });
  MODELES.push({ nom: 'OrdreRecetteDrrrsTousTypes', fichier: 'OrdreRecetteDrrrs.jrxml',
    commentaire: 'Ordre de recette DRRRS — les douze types' });
  MODELES.push({ nom: 'RapportTechniqueUssdAttribution', fichier: 'RapportTechniqueUssd.jrxml',
    commentaire: 'Rapport technique USSD — codes attribués (registre)' });
  MODELES.push({ nom: 'AttestationUssdAttribution', fichier: 'AttestationUssd.jrxml',
    commentaire: 'Décision d’attribution USSD — codes attribués (registre)' });
  MODELES.push({ nom: 'RapportTechniquePqAttribution', fichier: 'RapportTechniquePq.jrxml',
    commentaire: 'Rapport technique PQ — blocs attribués (registre)' });
  MODELES.push({ nom: 'AttestationPqAttribution', fichier: 'AttestationPq.jrxml',
    commentaire: 'Décision d’attribution PQ — blocs attribués (registre)' });

  /** Les evenements du registre, sur les classes USSD et PQ, et leur nouveau modele. */
  var REGISTRE = [
    { classe: PAQUET + 'ussd.DemandeUssd', evenement: 'RapportTechniqueUssd', modele: 'RapportTechniqueUssdAttribution' },
    { classe: PAQUET + 'pq.DemandePq', evenement: 'RapportTechniquePq', modele: 'RapportTechniquePqAttribution' }
  ];

  /**
   * Les montants des annexes, au referentiel : [type, cle, valeur, description]. Les cles
   * sont celles que lisent les services de drrrs-back (et CategorieDeclaratif.cleReferentiel).
   */
  var D = 'DECLARATIF_';
  var PARAMETRES = [
    ['FRAIS_DOSSIER_DRRRS', 'IMPLANTATION', '100000', 'Frais d’étude de dossier — implantation de station'],
    ['REDEVANCE_DRRRS', 'IMPLANTATION', '500000', 'Redevance d’implantation — implantation de station'],
    ['FRAIS_DOSSIER_DRRRS', 'INSTALLATEUR_DISTRIBUTEUR', '100000', 'Frais de dossier — installateur et/ou distributeur'],
    ['FRAIS_DOSSIER_DRRRS', 'SOUS_DISTRIBUTEUR', '50000', 'Frais de dossier — sous-distributeur seul'],
    ['REDEVANCE_DRRRS', 'INSTALLATEUR', '2000000', 'Redevance annuelle — installateur'],
    ['REDEVANCE_DRRRS', 'DISTRIBUTEUR', '1000000', 'Redevance annuelle — distributeur'],
    ['REDEVANCE_DRRRS', 'SOUS_DISTRIBUTEUR', '150000', 'Redevance annuelle — sous-distributeur'],
    ['FRAIS_DOSSIER_DRRRS', 'AERONEF', '200000', 'Frais de dossier — station à bord d’un aéronef'],
    ['FRAIS_DOSSIER_DRRRS', 'NAVIRE', '200000', 'Frais de dossier — station à bord d’un navire'],
    ['REDEVANCE_DRRRS', 'NAVIRE', '700000', 'Redevance annuelle — station à bord d’un navire'],
    ['FRAIS_DOSSIER_DRRRS', D + 'FOURNISSEUR_SVA', '300000', 'Frais d’instruction — fournisseur de SVA'],
    ['FRAIS_DOSSIER_DRRRS', D + 'OPERATEUR_DONNEES', '300000', 'Frais d’instruction — opérateur de traitement de données'],
    ['FRAIS_DOSSIER_DRRRS', D + 'FOURNISSEUR_INTERNET', '300000', 'Frais d’instruction — services internet sans réseau'],
    ['FRAIS_DOSSIER_DRRRS', D + 'SUPPORT_TRANSMISSION', '300000', 'Frais d’instruction — services support de transmission'],
    ['FRAIS_DOSSIER_DRRRS', D + 'KIOSQUE', '5000', 'Frais d’instruction — kiosque ou point de vente'],
    ['FRAIS_DOSSIER_DRRRS', D + 'CYBERCAFE', '10000', 'Frais d’instruction — cybercafé, point wifi'],
    ['FRAIS_DOSSIER_DRRRS', D + 'DISTRIBUTEUR_SERVICES', '100000', 'Frais d’instruction — distributeur de services'],
    ['FRAIS_DOSSIER_DRRRS', D + 'TERMINAL_GMPCS', '10000', 'Frais d’instruction — terminal GMPCS'],
    ['FRAIS_DOSSIER_DRRRS', D + 'STATION_RADIO_TEMPORAIRE', '100000', 'Frais d’instruction — station radio temporaire'],
    ['FRAIS_DOSSIER_DRRRS', D + 'APPAREIL_RADIOELECTRIQUE', '100000', 'Frais d’instruction — appareil radioélectrique'],
    ['FRAIS_DOSSIER_DRRRS', D + 'PLATEFORME_DIFFUSION', '100000', 'Frais d’instruction — plateforme de diffusion'],
    ['FRAIS_DOSSIER_DRRRS', D + 'PASSERELLE_SERVICES', '100000', 'Frais d’instruction — passerelle de services'],
    ['CONTREPARTIE_DRRRS', D + 'FOURNISSEUR_SVA', '500000', 'Contrepartie financière — fournisseur de SVA'],
    ['CONTREPARTIE_DRRRS', D + 'OPERATEUR_DONNEES', '500000', 'Contrepartie financière — opérateur de traitement de données'],
    ['CONTREPARTIE_DRRRS', D + 'FOURNISSEUR_INTERNET', '500000', 'Contrepartie financière — services internet sans réseau'],
    ['CONTREPARTIE_DRRRS', D + 'SUPPORT_TRANSMISSION', '500000', 'Contrepartie financière — services support de transmission'],
    ['CONTREPARTIE_DRRRS', D + 'DISTRIBUTEUR_SERVICES', '500000', 'Contrepartie financière — distributeur de services'],
    ['REDEVANCE_DRRRS', D + 'KIOSQUE', '25000', 'Redevance annuelle — kiosque ou point de vente'],
    ['REDEVANCE_DRRRS', D + 'CYBERCAFE', '100000', 'Redevance annuelle — cybercafé, point wifi'],
    ['REDEVANCE_DRRRS', D + 'TERMINAL_GMPCS', '50000', 'Redevance annuelle — terminal GMPCS'],
    ['REDEVANCE_DRRRS', D + 'APPAREIL_RADIOELECTRIQUE', '500000', 'Redevance annuelle — appareil radioélectrique']
  ];

  /** Les codes comptables que lisent les services (cles de CODE_COMPTABLE) ; valeurs a fournir. */
  var CODES_COMPTABLES = ['REDEVANCE_IMPLANTATION', 'REDEVANCE_INSTALLATEUR', 'REDEVANCE_NAVIRE',
    'CONTREPARTIE_DECLARATIF', 'REDEVANCE_DECLARATIF'];

  // ------------------------------------------------------------------ acces

  /**
   * Le jeton de la session ouverte dans la page : le cookie `token` du front DRRRS, sinon un jeton
   * (JWT) garde dans le stockage de la page, comme peut le faire le front du kernel. Il ne quitte
   * jamais la page : il n'accompagne que les appels au kernel et au referentiel.
   */
  function jetonDeLaPage() {
    var m = String(document.cookie || '').match(/(?:^|;\s*)token=([^;]*)/);
    if (m && m[1]) { return decodeURIComponent(m[1]); }
    var stockages = [];
    try { if (window.localStorage) { stockages.push(window.localStorage); } } catch (e) { /* stockage refuse */ }
    try { if (window.sessionStorage) { stockages.push(window.sessionStorage); } } catch (e) { /* stockage refuse */ }
    for (var s = 0; s < stockages.length; s++) {
      for (var i = 0; i < stockages[s].length; i++) {
        var brut = String(stockages[s].getItem(stockages[s].key(i)) || '').replace(/^"|"$/g, '').replace(/^Bearer\s+/, '');
        if (/^eyJ[\w-]+\.[\w-]+\.[\w-]+$/.test(brut)) { return 'Bearer ' + brut; }
      }
    }
    return '';
  }

  function entetes(json) {
    var jeton = jetonDeLaPage();
    if (!jeton) { throw new Error('Aucun jeton : se connecter dans cette page avant de lancer le script.'); }
    var h = { Authorization: jeton.indexOf('Bearer') === 0 ? jeton : 'Bearer ' + jeton, Application: 'kernel' };
    if (json) { h['Content-Type'] = 'application/json'; }
    return h;
  }

  async function lire(url) {
    var r = await fetch(url, { headers: entetes(false) });
    if (!r.ok) { throw new Error('GET ' + url + ' -> HTTP ' + r.status); }
    var t = await r.text();
    return t ? JSON.parse(t) : null;
  }

  /** Toutes les lignes d'une liste, page par page (le kernel rend un tableau ou une page). */
  async function tout(url) {
    var lignes = [];
    for (var page = 0; page < 50; page++) {
      var j = await lire(url + (url.indexOf('?') < 0 ? '?' : '&') + 'page=' + page + '&size=500');
      if (Array.isArray(j)) { return lignes.concat(j); }
      var contenu = (j && j.content) || [];
      lignes = lignes.concat(contenu);
      if (!j || j.last !== false || !contenu.length) { return lignes; }
    }
    return lignes;
  }

  /** Une ecriture ; en simulation, rien ne part : la ligne du journal dit ce qui serait fait. */
  async function ecrire(journal, simuler, methode, url, corps, libelle) {
    if (simuler) {
      journal.push('SIMULATION  ' + libelle);
      return { ok: true, status: 0, json: null, simule: true };
    }
    var options = { method: methode, headers: entetes(!(corps instanceof FormData)) };
    if (corps instanceof FormData) { options.body = corps; }
    else if (corps !== undefined) { options.body = JSON.stringify(corps); }
    var r = await fetch(url, options);
    var texte = await r.text();
    var json = null;
    try { json = texte ? JSON.parse(texte) : null; } catch (e) { json = null; }
    journal.push((r.ok ? 'OK ' : 'ERREUR ') + r.status + '  ' + libelle);
    if (!r.ok) {
      var detail = (json && (json.title || json.message || json.detail)) || texte.slice(0, 200);
      throw new Error(libelle + ' -> HTTP ' + r.status + ' ' + detail);
    }
    return { ok: true, status: r.status, json: json };
  }

  function idClasse(e) {
    return e.classesId !== undefined && e.classesId !== null ? e.classesId : (e.classes ? e.classes.id : null);
  }

  function nomEvenement(e) { return e.evtName || e.alias; }

  function ids(liste) {
    return (liste || []).map(function (x) { return x.id; }).sort(function (a, b) { return a - b; }).join(',');
  }

  async function detailClasse(id) {
    try { return await lire(K + 'acl-class/' + id); }
    catch (e) { return await lire(K + 'acl-classes/' + id); }
  }

  /** Ce que le kernel tient aujourd'hui, en une lecture. */
  async function etat() {
    var res = await Promise.all([
      tout(K + 'acl-class'), tout(K + 'ref-event-types'), tout(K + 'jrxmlTemplates'),
      tout(K + 'ref-sequence-formats'), tout(K + 'cmis-classification-tempates')
    ]);
    return { classes: res[0], evenements: res[1], modeles: res[2], sequences: res[3], cmis: res[4] };
  }

  function classeDuType(e, t) {
    return e.classes.find(function (c) { return c.classe === PAQUET + t.pkg + '.Demande' + t.X; }) || null;
  }

  function evenementsDe(e, idCl) {
    return e.evenements.filter(function (ev) { return idClasse(ev) === idCl; });
  }

  async function parametre(type, cle) {
    var j = await lire(R + 'parametres?type.equals=' + encodeURIComponent(type)
      + '&cle.equals=' + encodeURIComponent(cle) + '&size=20');
    var lignes = Array.isArray(j) ? j : ((j && j.content) || []);
    return lignes.find(function (p) { return p.type === type && p.cle === cle; }) || null;
  }

  async function groupesKeycloak() {
    var brut = await lire(K + 'keycloak/groupss');
    var tous = [];
    (function aplatir(gs) {
      (gs || []).forEach(function (g) { tous.push(g); aplatir(g.subGroups || g.children); });
    })(Array.isArray(brut) ? brut : ((brut && brut.content) || []));
    for (var i = 0; i < tous.length; i++) {
      var roles = await lire(K + 'keycloak/groups/' + encodeURIComponent(tous[i].id) + '/roles-by-id');
      tous[i].roles = (roles || []).map(function (r) { return r.name; });
    }
    return tous;
  }

  /** Les roles que chaque groupe doit recevoir : ceux du type, la ou le groupe a ceux du Reseau. */
  function rolesVoulus(groupe) {
    var a = groupe.roles;
    var voulus = [];
    TYPES.forEach(function (t) {
      var r = t.role;
      if (a.indexOf('reseau_can_create_reseau') >= 0) { voulus.push(r + '_can_create_' + r); }
      if (a.indexOf('reseau_can_edit_reseau') >= 0) { voulus.push(r + '_can_edit_' + r); }
      if (a.indexOf('reseau_can_read_reseau') >= 0) { voulus.push(r + '_can_read_' + r); }
      if (a.indexOf('can_access_menu_drrrs_reseauprivee') >= 0) {
        voulus.push(t.menu);
        voulus.push(t.section);
      }
    });
    return voulus.filter(function (v, i) { return voulus.indexOf(v) === i; });
  }

  /**
   * La date de debut de validite des modeles : la veille. Un modele date du lendemain reste
   * inactif (c'est arrive le 30/09 avec une date en 2027) ; la veille laisse une marge si la date
   * du poste est en avance sur celle du serveur, apres minuit par exemple.
   */
  function dateDeValidite() {
    var d = new Date(Date.now() - 24 * 3600 * 1000);
    var p = function (n) { return (n < 10 ? '0' : '') + n; };
    return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
  }

  function rendre(titre, lignes) {
    var texte = titre + '\n' + lignes.map(function (l) { return '  ' + l; }).join('\n');
    if (typeof console !== 'undefined') { console.log(texte); }
    kcfg.dernier = texte;
    return texte;
  }

  // ------------------------------------------------------------- inventaire

  async function inventaire() {
    var e = await etat();
    var l = [];
    var reseau = e.classes.find(function (c) { return c.id === CLASSE_RESEAU; });
    var evReseau = evenementsDe(e, CLASSE_RESEAU).map(nomEvenement);
    l.push('Classe Reseau 45 : ' + (reseau ? reseau.classe + ', ' + evReseau.length + ' evenements' : 'ABSENTE'));
    var sources = {};
    evenementsAttendus('X').forEach(function (x) { sources[x.source] = true; });
    var manquantesSource = Object.keys(sources).filter(function (s) { return evReseau.indexOf(s) < 0; });
    if (manquantesSource.length) { l.push('  evenements absents de la classe 45 : ' + manquantesSource.join(', ')); }
    var seqReseau = e.sequences.find(function (s) { return s.name === 'seq_demande_reseau'; });
    l.push('Sequence modele seq_demande_reseau : ' + (seqReseau ? 'presente (format ' + seqReseau.format + ')' : 'ABSENTE'));
    l.push('Modele CMIS 14 : ' + (e.cmis.some(function (c) { return c.id === CMIS_RESEAU; }) ? 'present' : 'ABSENT'));

    l.push('');
    l.push('CLASSES DES CINQ TYPES');
    for (var i = 0; i < TYPES.length; i++) {
      var t = TYPES[i];
      var c = classeDuType(e, t);
      if (!c) {
        var seqLibre = !e.sequences.some(function (s) { return s.name === t.seq; });
        l.push('Demande' + t.X + ' : ABSENTE -> a cloner depuis la 45 (sequence ' + t.seq
          + (seqLibre ? ' a creer' : ' deja presente') + ')');
        continue;
      }
      var d = await detailClasse(c.id);
      var noms = evenementsDe(e, c.id).map(nomEvenement);
      var manquants = evenementsAttendus(t.X).map(function (x) { return x.nom; })
        .filter(function (n) { return noms.indexOf(n) < 0; });
      l.push('Demande' + t.X + ' : id ' + c.id + ', fwProcess ' + d.fwProcess + ', sequence ' + d.sequenceNameFM
        + ', table ' + d.tableName + ', CMIS ' + (d.cmisClassificationTempateDTO ? d.cmisClassificationTempateDTO.name : 'AUCUN')
        + ', ' + noms.length + ' evenements' + (manquants.length ? ' (manquent : ' + manquants.join(', ') + ')' : ''));
    }

    l.push('');
    l.push('MODELES JASPER (25)');
    var presents = [], absents = [];
    MODELES.forEach(function (m) {
      var x = e.modeles.find(function (y) { return y.templatename === m.nom; });
      if (x) { presents.push(m.nom + ' (' + x.id + ')'); } else { absents.push(m.nom); }
    });
    l.push('presents : ' + (presents.join(', ') || 'aucun'));
    l.push('a creer : ' + (absents.join(', ') || 'aucun'));
    var ancien = e.modeles.find(function (y) { return y.templatename === 'OrdreRecetteDrrrs'; });
    l.push('OrdreRecetteDrrrs (sept premiers types) : ' + (ancien ? 'id ' + ancien.id : 'ABSENT'));

    l.push('');
    l.push('REGISTRE (USSD, PQ)');
    REGISTRE.forEach(function (r) {
      var c = e.classes.find(function (x) { return x.classe === r.classe; });
      var ev = c && evenementsDe(e, c.id).find(function (x) { return nomEvenement(x) === r.evenement; });
      l.push(r.evenement + ' : ' + (ev ? 'evenement ' + ev.id + ', a relier a ' + r.modele : 'EVENEMENT INTROUVABLE'));
    });

    l.push('');
    l.push('REFERENTIEL');
    var manquentP = [], differentsP = [];
    for (var j = 0; j < PARAMETRES.length; j++) {
      var p = PARAMETRES[j];
      var x = await parametre(p[0], p[1]);
      if (!x) { manquentP.push(p[0] + '/' + p[1]); }
      else if (String(x.valeur).replace(/\s/g, '') !== p[2]) { differentsP.push(p[0] + '/' + p[1] + ' = ' + x.valeur + ' (annexe : ' + p[2] + ')'); }
    }
    l.push((PARAMETRES.length - manquentP.length) + '/' + PARAMETRES.length + ' parametres presents');
    if (manquentP.length) { l.push('a creer : ' + manquentP.join(', ')); }
    if (differentsP.length) { l.push('VALEURS DIFFERENTES : ' + differentsP.join(' ; ')); }
    var codes = [];
    for (var k = 0; k < CODES_COMPTABLES.length; k++) {
      var cc = await parametre('CODE_COMPTABLE', CODES_COMPTABLES[k]);
      codes.push(CODES_COMPTABLES[k] + (cc ? ' = ' + cc.valeur : ' absent'));
    }
    var fd = await parametre('CODE_COMPTABLE', 'FRAIS_DOSSIER_DRRRS');
    codes.push('FRAIS_DOSSIER_DRRRS' + (fd ? ' = ' + fd.valeur : ' absent'));
    l.push('codes comptables : ' + codes.join(', '));

    l.push('');
    l.push('ROLES KEYCLOAK');
    var roles = (await lire(K + 'keycloak/roles') || []).map(function (r) { return r.name; });
    var attendus = [];
    TYPES.forEach(function (t) {
      ['create', 'edit', 'read'].forEach(function (a) { attendus.push(t.role + '_can_' + a + '_' + t.role); });
      attendus.push(t.menu); attendus.push(t.section);
    });
    attendus = attendus.filter(function (v, i) { return attendus.indexOf(v) === i; });
    var absentsR = attendus.filter(function (r) { return roles.indexOf(r) < 0; });
    l.push((attendus.length - absentsR.length) + '/' + attendus.length + ' roles presents dans Keycloak');
    if (absentsR.length) { l.push('A CREER DANS LA CONSOLE KEYCLOAK (realm ARCEP, client kernelClient) : ' + absentsR.join(', ')); }
    var groupes = await groupesKeycloak();
    groupes.forEach(function (g) {
      var manque = rolesVoulus(g).filter(function (r) { return g.roles.indexOf(r) < 0; });
      if (manque.length) { l.push(g.name + ' : a recevoir ' + manque.join(', ')); }
    });
    return rendre('INVENTAIRE (lecture seule)', l);
  }

  // ----------------------------------------------------------------- classes

  async function classes(options) {
    var simuler = !!(options && options.simuler);
    var j = [];
    try {
      var e = await etat();
      var modeleSeq = e.sequences.find(function (s) { return s.name === 'seq_demande_reseau'; });
      var cmisSource = e.cmis.find(function (c) { return c.id === CMIS_RESEAU; });
      if (!modeleSeq || !cmisSource) { throw new Error('seq_demande_reseau ou le modele CMIS 14 introuvable'); }
      var sourcesReseau = {};
      evenementsDe(e, CLASSE_RESEAU).forEach(function (ev) { sourcesReseau[nomEvenement(ev)] = ev; });

      for (var i = 0; i < TYPES.length; i++) {
        var t = TYPES[i];
        var simple = 'Demande' + t.X;
        var fq = PAQUET + t.pkg + '.' + simple;
        var c = classeDuType(e, t);
        var clonee = false;

        if (!c) {
          if (!e.sequences.some(function (s) { return s.name === t.seq; })) {
            await ecrire(j, simuler, 'POST', K + 'ref-sequence-formats', {
              name: t.seq, description: 'compteur demande ' + t.pkg, format: modeleSeq.format, counter: 0,
              limite: 0, step: 1, resetInterval: 'NEVER', checkDigit: modeleSeq.checkDigit
            }, 'sequence ' + t.seq);
          }
          var q = new URLSearchParams({ name: simple, classe: fq, label: simple }).toString();
          var r = await ecrire(j, simuler, 'POST', K + 'clone-acl-class/' + CLASSE_RESEAU + '?' + q, undefined,
            'clonage de la classe 45 en ' + simple);
          if (simuler) {
            j.push('SIMULATION  ' + simple + ' : fwProcess process' + t.X + ', table drrrs.' + simple + ', sequence '
              + t.seq + ', evenements renommes (' + Object.keys(renommage(t.X)).length + '), modele CMIS ' + simple);
            continue;
          }
          c = r.json && r.json.aclClass;
          if (!c || !c.id) { throw new Error('clonage de ' + simple + ' : reponse sans aclClass'); }
          clonee = true;
        }

        // --- la classe : circuit, table et sequence (le clonage garde ceux du Reseau)
        var cl = await detailClasse(c.id);
        var correction = {};
        if (cl.fwProcess !== 'process' + t.X) { correction.fwProcess = 'process' + t.X; }
        if (clonee) {
          correction.tableName = 'drrrs.' + simple;
          correction.sequenceNameFM = t.seq;
        } else if (!cl.sequenceNameFM) {
          if (!e.sequences.some(function (s) { return s.name === t.seq; })) {
            await ecrire(j, simuler, 'POST', K + 'ref-sequence-formats', {
              name: t.seq, description: 'compteur demande ' + t.pkg, format: modeleSeq.format, counter: 0,
              limite: 0, step: 1, resetInterval: 'NEVER', checkDigit: modeleSeq.checkDigit
            }, 'sequence ' + t.seq);
          }
          correction.sequenceNameFM = t.seq;
        }

        // --- le modele de classement CMIS (sans lui, les pieces jointes sont refusees)
        if (!cl.cmisClassificationTempateDTO) {
          var tpl = e.cmis.find(function (x) { return x.name === simple; });
          if (!tpl) {
            var corpsCmis = Object.assign({}, cmisSource, { name: simple,
              pathFM: String(cmisSource.pathFM).replace('DemandeReseau', simple) });
            delete corpsCmis.id;
            await ecrire(j, simuler, 'POST', K + 'cmis-classification-tempate', corpsCmis, 'modele CMIS ' + simple);
            if (!simuler) {
              e.cmis = await tout(K + 'cmis-classification-tempates');
              tpl = e.cmis.find(function (x) { return x.name === simple; });
              if (!tpl) { throw new Error('modele CMIS ' + simple + ' introuvable apres creation'); }
            }
          }
          if (tpl) { correction.cmisClassificationTempateDTO = tpl; }
          else { j.push('SIMULATION  ' + simple + ' : rattachement du modele CMIS'); }
        }

        if (Object.keys(correction).length) {
          await ecrire(j, simuler, 'PUT', K + 'acl-class', Object.assign({}, cl, correction),
            'classe ' + simple + ' (' + c.id + ') : ' + Object.keys(correction).join(', '));
        } else {
          j.push('deja en ordre  classe ' + simple + ' (' + c.id + ')');
        }

        // --- les evenements : ceux du clonage renommes, les manquants copies de la 45
        var evs = clonee ? (await tout(K + 'ref-event-types?classesId.equals=' + c.id))
          .filter(function (ev) { return idClasse(ev) === c.id; }) : evenementsDe(e, c.id);
        var noms = renommage(t.X);
        for (var k = 0; k < evs.length; k++) {
          var nom = nomEvenement(evs[k]);
          if (!noms[nom] && evs[k].className === simple) { continue; }
          var complet = await lire(K + 'ref-event-types/' + evs[k].id);
          var nouveau = noms[nom] || nom;
          await ecrire(j, simuler, 'PUT', K + 'ref-event-types',
            Object.assign({}, complet, { alias: nouveau, evtName: nouveau, className: simple }),
            'evenement ' + evs[k].id + ' : ' + nom + ' -> ' + nouveau + ' (' + simple + ')');
          evs[k] = Object.assign({}, evs[k], { alias: nouveau, evtName: nouveau, className: simple });
        }
        var presents = evs.map(nomEvenement);
        var attendus = evenementsAttendus(t.X);
        for (var a = 0; a < attendus.length; a++) {
          if (presents.indexOf(attendus[a].nom) >= 0) { continue; }
          var src = sourcesReseau[attendus[a].source];
          if (!src) { throw new Error('evenement source ' + attendus[a].source + ' absent de la classe 45'); }
          var copie = await lire(K + 'ref-event-types/' + src.id);
          ['id', 'sysdateCreated', 'sysdateUpdated', 'syscreatedBy', 'sysupdatedBy'].forEach(function (x) { delete copie[x]; });
          Object.assign(copie, { classes: { id: c.id }, classesId: c.id, className: simple, alias: attendus[a].nom,
            evtName: attendus[a].nom, reportTemplate: [], notificationTemplates: [], emailTemplates: [], fctCallTemplate: [] });
          await ecrire(j, simuler, 'POST', K + 'ref-event-types', copie, 'evenement ' + attendus[a].nom + ' (' + simple + ')');
        }
      }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('CLASSES' + (simuler ? ' (simulation)' : ''), j);
  }

  // ----------------------------------------------------------------- modeles

  async function modeles(options) {
    var simuler = !!(options && options.simuler);
    var j = [];
    try {
      var e = await etat();
      var images = null;
      for (var i = 0; i < MODELES.length; i++) {
        var m = MODELES[i];
        if (e.modeles.some(function (x) { return x.templatename === m.nom; })) {
          j.push('deja present  ' + m.nom);
          continue;
        }
        var reponse = await fetch(F + m.fichier);
        var code = reponse.ok ? await reponse.text() : '';
        if (code.indexOf('<?xml') !== 0) { throw new Error(m.fichier + ' illisible sur ' + F + ' (kernel/servir.py lance ?)'); }
        var r = await ecrire(j, simuler, 'POST', K + 'jrxmlTemplateExecuteUpdating', {
          templatename: m.nom, validFromDate: dateDeValidite(), code: code, schema: '', outputFormat: 'PDF',
          moduleUIId: 5, moduleUIName: 'drrrs', comment: m.commentaire
        }, 'modele ' + m.nom + ' <- ' + m.fichier + ' (' + code.length + ' caracteres)');
        if (simuler) { continue; }
        var id = r.json && r.json.id;
        if (!id) { throw new Error('modele ' + m.nom + ' : reponse sans id'); }
        if (!images) {
          var res = await lire(K + 'get-all-resources?templateId=' + MODELE_IMAGES);
          images = (Array.isArray(res) ? res : ((res && res.content) || []))
            .filter(function (x) { return IMAGES.indexOf(x.name) >= 0; });
          if (images.length !== IMAGES.length) { throw new Error('images du modele ' + MODELE_IMAGES + ' incompletes'); }
        }
        for (var k = 0; k < images.length; k++) {
          var img = images[k];
          var octets = Uint8Array.from(atob(img.fileContent), function (ch) { return ch.charCodeAt(0); });
          var fd = new FormData();
          fd.append('file', new Blob([octets], { type: 'image/png' }), img.name + '.' + (img.fileType || 'png'));
          fd.append('templateId', String(id));
          fd.append('name', img.name);
          await ecrire(j, false, 'POST', K + 'create-file', fd, 'image ' + img.name + ' -> modele ' + id);
        }
      }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('MODELES' + (simuler ? ' (simulation)' : ''), j);
  }

  // ------------------------------------------------------------------- liens

  async function liens(options) {
    var simuler = !!(options && options.simuler);
    var j = [];
    try {
      var e = await etat();
      var idModele = {};
      e.modeles.forEach(function (m) { idModele[m.templatename] = m.id; });
      var sources = {};
      evenementsDe(e, CLASSE_RESEAU).forEach(function (ev) { sources[nomEvenement(ev)] = ev; });
      var notifSource = {};

      var lier = async function (ev, champ, voulu, libelle) {
        var complet = await lire(K + 'ref-event-types/' + ev.id);
        if (ids(complet[champ]) === ids(voulu)) { j.push('deja relie  ' + libelle); return; }
        var corps = Object.assign({}, complet);
        corps[champ] = voulu.map(function (x) { return { id: x.id }; });
        await ecrire(j, simuler, 'PUT', K + 'ref-event-types', corps,
          libelle + ' : ' + champ + ' ' + (ids(complet[champ]) || 'vide') + ' -> ' + ids(voulu));
      };

      for (var i = 0; i < TYPES.length; i++) {
        var t = TYPES[i];
        var c = classeDuType(e, t);
        if (!c) { j.push('classe Demande' + t.X + ' absente : lancer kcfg.classes() d\'abord'); continue; }
        var evs = evenementsDe(e, c.id);
        var attendus = evenementsAttendus(t.X);
        for (var a = 0; a < attendus.length; a++) {
          var x = attendus[a];
          var ev = evs.find(function (y) { return nomEvenement(y) === x.nom; });
          if (!ev) { j.push('EVENEMENT ABSENT  ' + x.nom + ' (Demande' + t.X + ')'); continue; }
          if (x.modele) {
            if (!idModele[x.modele]) { j.push('MODELE ABSENT  ' + x.modele + ' : lancer kcfg.modeles() d\'abord'); continue; }
            await lier(ev, 'reportTemplate', [{ id: idModele[x.modele] }], x.nom + ' (Demande' + t.X + ')');
          } else {
            if (!notifSource[x.source]) {
              if (!sources[x.source]) { j.push('SOURCE ABSENTE  ' + x.source + ' (classe 45)'); continue; }
              notifSource[x.source] = (await lire(K + 'ref-event-types/' + sources[x.source].id)).notificationTemplates || [];
            }
            await lier(ev, 'notificationTemplates', notifSource[x.source], x.nom + ' (Demande' + t.X + ')');
          }
        }
      }
      for (var r = 0; r < REGISTRE.length; r++) {
        var g = REGISTRE[r];
        var cl = e.classes.find(function (y) { return y.classe === g.classe; });
        var evR = cl && evenementsDe(e, cl.id).find(function (y) { return nomEvenement(y) === g.evenement; });
        if (!evR) { j.push('EVENEMENT ABSENT  ' + g.evenement); continue; }
        if (!idModele[g.modele]) { j.push('MODELE ABSENT  ' + g.modele + ' : lancer kcfg.modeles() d\'abord'); continue; }
        await lier(evR, 'reportTemplate', [{ id: idModele[g.modele] }], g.evenement + ' (registre)');
      }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('LIENS' + (simuler ? ' (simulation)' : ''), j);
  }

  // ------------------------------------------------------------- referentiel

  async function referentiel(options) {
    var simuler = !!(options && options.simuler);
    var j = [];
    try {
      for (var i = 0; i < PARAMETRES.length; i++) {
        var p = PARAMETRES[i];
        var x = await parametre(p[0], p[1]);
        if (x) {
          j.push((String(x.valeur).replace(/\s/g, '') === p[2] ? 'deja present  ' : 'PRESENT AVEC UNE AUTRE VALEUR (non modifie)  ')
            + p[0] + '/' + p[1] + ' = ' + x.valeur);
          continue;
        }
        await ecrire(j, simuler, 'POST', R + 'parametres', { type: p[0], cle: p[1], valeur: p[2], description: p[3], ordre: null },
          p[0] + '/' + p[1] + ' = ' + p[2]);
      }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('REFERENTIEL' + (simuler ? ' (simulation)' : ''), j);
  }

  /**
   * Les codes comptables, quand la comptabilite les a donnes : { REDEVANCE_NAVIRE: '...' }.
   * Un code deja present n'est remplace que sur { remplacer: true }.
   */
  async function codesComptables(valeurs, options) {
    var simuler = !!(options && options.simuler);
    var remplacer = !!(options && options.remplacer);
    var j = [];
    try {
      var cles = Object.keys(valeurs || {});
      if (!cles.length) { throw new Error('aucun code fourni ; cles attendues : ' + CODES_COMPTABLES.join(', ')); }
      for (var i = 0; i < cles.length; i++) {
        var cle = cles[i];
        var valeur = String(valeurs[cle]).trim();
        if (CODES_COMPTABLES.indexOf(cle) < 0 && cle !== 'FRAIS_DOSSIER_DRRRS') {
          throw new Error('cle inconnue ' + cle + ' ; cles attendues : ' + CODES_COMPTABLES.join(', ') + ', FRAIS_DOSSIER_DRRRS');
        }
        var x = await parametre('CODE_COMPTABLE', cle);
        if (!x) {
          await ecrire(j, simuler, 'POST', R + 'parametres', { type: 'CODE_COMPTABLE', cle: cle, valeur: valeur,
            description: 'Code nature ' + cle + ' (DRRRS)', ordre: null }, 'CODE_COMPTABLE/' + cle + ' = ' + valeur);
        } else if (String(x.valeur) === valeur) {
          j.push('deja present  CODE_COMPTABLE/' + cle + ' = ' + valeur);
        } else if (remplacer) {
          await ecrire(j, simuler, 'PUT', R + 'parametres/' + x.id, Object.assign({}, x, { valeur: valeur }),
            'CODE_COMPTABLE/' + cle + ' : ' + x.valeur + ' -> ' + valeur);
        } else {
          j.push('PRESENT AVEC UNE AUTRE VALEUR (non modifie, passer { remplacer: true })  CODE_COMPTABLE/' + cle + ' = ' + x.valeur);
        }
      }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('CODES COMPTABLES' + (simuler ? ' (simulation)' : ''), j);
  }

  // ------------------------------------------------------------------- roles

  async function roles(options) {
    var simuler = !!(options && options.simuler);
    var j = [];
    try {
      var clientRoles = await lire(K + 'keycloak/roles') || [];
      var parNom = {};
      clientRoles.forEach(function (r) { parNom[r.name] = r; });
      var groupes = await groupesKeycloak();
      var absents = [];
      for (var i = 0; i < groupes.length; i++) {
        var g = groupes[i];
        var manque = rolesVoulus(g).filter(function (r) { return g.roles.indexOf(r) < 0; });
        var possibles = manque.filter(function (r) { return parNom[r]; });
        manque.filter(function (r) { return !parNom[r]; }).forEach(function (r) {
          if (absents.indexOf(r) < 0) { absents.push(r); }
        });
        if (!possibles.length) { continue; }
        await ecrire(j, simuler, 'POST', K + 'keycloak/groups/' + encodeURIComponent(g.id) + '/role-mappings/clients/' + CLIENT_KC,
          possibles.map(function (r) { return { id: parNom[r].id, name: r }; }),
          g.name + ' : ' + possibles.join(', '));
      }
      if (absents.length) {
        j.push('ROLES ABSENTS DE KEYCLOAK, a creer dans la console (realm ARCEP, client kernelClient), puis relancer : '
          + absents.join(', '));
      }
      if (!j.length) { j.push('rien a attribuer : chaque groupe a deja les roles des cinq types'); }
    } catch (err) {
      j.push('ARRET : ' + err.message);
    }
    return rendre('ROLES' + (simuler ? ' (simulation)' : ''), j);
  }

  // ---------------------------------------------------------------- verifier

  async function verifier() {
    var pb = [];
    var ok = { classes: 0, evenements: 0, modeles: 0, liens: 0, parametres: 0, roles: 0 };
    var e = await etat();
    var idModele = {};
    e.modeles.forEach(function (m) { idModele[m.templatename] = m.id; });
    var sources = {};
    evenementsDe(e, CLASSE_RESEAU).forEach(function (ev) { sources[nomEvenement(ev)] = ev; });
    var notifSource = {};

    for (var i = 0; i < TYPES.length; i++) {
      var t = TYPES[i];
      var simple = 'Demande' + t.X;
      var c = classeDuType(e, t);
      if (!c) { pb.push('classe ' + simple + ' absente'); continue; }
      var cl = await detailClasse(c.id);
      var defauts = [];
      if (cl.fwProcess !== 'process' + t.X) { defauts.push('fwProcess ' + cl.fwProcess); }
      if (!cl.sequenceNameFM || cl.sequenceNameFM === 'seq_demande_reseau') { defauts.push('sequence ' + cl.sequenceNameFM); }
      if (cl.tableName === 'drrrs.DemandeReseau') { defauts.push('table du Reseau'); }
      if (!cl.cmisClassificationTempateDTO) { defauts.push('pas de modele CMIS'); }
      if (defauts.length) { pb.push(simple + ' : ' + defauts.join(', ')); } else { ok.classes++; }

      var evs = evenementsDe(e, c.id);
      var attendus = evenementsAttendus(t.X);
      for (var a = 0; a < attendus.length; a++) {
        var x = attendus[a];
        var ev = evs.find(function (y) { return nomEvenement(y) === x.nom; });
        if (!ev) { pb.push('evenement absent ' + x.nom + ' (' + simple + ')'); continue; }
        ok.evenements++;
        var complet = await lire(K + 'ref-event-types/' + ev.id);
        if (x.modele) {
          if (ids(complet.reportTemplate) !== String(idModele[x.modele] || '')) {
            pb.push('lien ' + x.nom + ' (' + simple + ') : ' + (ids(complet.reportTemplate) || 'aucun') + ', attendu ' + x.modele);
          } else { ok.liens++; }
        } else {
          if (!notifSource[x.source]) {
            notifSource[x.source] = sources[x.source]
              ? ((await lire(K + 'ref-event-types/' + sources[x.source].id)).notificationTemplates || []) : [];
          }
          if (ids(complet.notificationTemplates) !== ids(notifSource[x.source])) {
            pb.push('notification ' + x.nom + ' (' + simple + ') : ' + (ids(complet.notificationTemplates) || 'aucune')
              + ', attendu ' + ids(notifSource[x.source]));
          } else { ok.liens++; }
        }
      }
    }

    for (var r = 0; r < REGISTRE.length; r++) {
      var g = REGISTRE[r];
      var clr = e.classes.find(function (y) { return y.classe === g.classe; });
      var evR = clr && evenementsDe(e, clr.id).find(function (y) { return nomEvenement(y) === g.evenement; });
      if (!evR) { pb.push('evenement absent ' + g.evenement); continue; }
      var cr = await lire(K + 'ref-event-types/' + evR.id);
      if (ids(cr.reportTemplate) !== String(idModele[g.modele] || '')) {
        pb.push('lien ' + g.evenement + ' : ' + (ids(cr.reportTemplate) || 'aucun') + ', attendu ' + g.modele);
      } else { ok.liens++; }
    }

    for (var m = 0; m < MODELES.length; m++) {
      var mo = MODELES[m];
      if (!idModele[mo.nom]) { pb.push('modele absent ' + mo.nom); continue; }
      var detail = await lire(K + 'jrxmlTemplateExecute/' + idModele[mo.nom]);
      var reponse = await fetch(F + mo.fichier);
      var local = reponse.ok ? await reponse.text() : null;
      var res = await lire(K + 'get-all-resources?templateId=' + idModele[mo.nom]);
      var noms = (Array.isArray(res) ? res : ((res && res.content) || [])).map(function (y) { return y.name; }).sort().join(',');
      if (local === null) { pb.push('fichier local illisible ' + mo.fichier); }
      else if (detail.code !== local) { pb.push('modele ' + mo.nom + ' : code different de ' + mo.fichier); }
      else if (noms !== IMAGES.slice().sort().join(',')) { pb.push('modele ' + mo.nom + ' : images ' + (noms || 'aucune')); }
      else { ok.modeles++; }
    }

    for (var p = 0; p < PARAMETRES.length; p++) {
      var pa = PARAMETRES[p];
      var v = await parametre(pa[0], pa[1]);
      if (!v) { pb.push('parametre absent ' + pa[0] + '/' + pa[1]); }
      else if (String(v.valeur).replace(/\s/g, '') !== pa[2]) { pb.push('parametre ' + pa[0] + '/' + pa[1] + ' = ' + v.valeur + ', annexe ' + pa[2]); }
      else { ok.parametres++; }
    }

    var groupes = await groupesKeycloak();
    groupes.forEach(function (gr) {
      var manque = rolesVoulus(gr).filter(function (ro) { return gr.roles.indexOf(ro) < 0; });
      if (manque.length) { pb.push('groupe ' + gr.name + ' sans ' + manque.join(', ')); } else { ok.roles++; }
    });

    var lignes = ['classes en ordre ' + ok.classes + '/5, evenements ' + ok.evenements + '/65, liens ' + ok.liens + '/67, modeles '
      + ok.modeles + '/25, parametres ' + ok.parametres + '/' + PARAMETRES.length + ', groupes en ordre ' + ok.roles + '/' + groupes.length];
    lignes.push(pb.length ? pb.length + ' ECART(S) :' : 'AUCUN ECART');
    pb.forEach(function (x) { lignes.push('- ' + x); });
    return rendre('VERIFICATION (lecture seule)', lignes);
  }

  var kcfg = {
    inventaire: inventaire, classes: classes, modeles: modeles, liens: liens, referentiel: referentiel,
    codesComptables: codesComptables, roles: roles, verifier: verifier,
    TYPES: TYPES, MODELES: MODELES, PARAMETRES: PARAMETRES, CODES_COMPTABLES: CODES_COMPTABLES, dernier: ''
  };
  (typeof window !== 'undefined' ? window : globalThis).kcfg = kcfg;
  return 'kcfg charge : ' + Object.keys(kcfg).filter(function (k) { return typeof kcfg[k] === 'function'; }).join(', ');
})();

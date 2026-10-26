// Banc d'essai de kernel/configuration.js contre un faux kernel en memoire : aucun appel reseau.
// Le faux kernel reproduit les comportements releves sur ARCEP-DEV les 05/10 et 16/10/2026 :
// le clonage d'une classe met son nom dans fwProcess, garde la table et la sequence du Reseau,
// copie les evenements SANS leurs liens et ne pose pas de modele CMIS ; un nom de sequence depasse
// 20 caracteres est refuse ; un modele de meme nom est refuse ; le jeton est exige.
//   node kernel/essai_configuration.mjs
import fs from 'node:fs';
import path from 'node:path';
import assert from 'node:assert/strict';
import { fileURLToPath } from 'node:url';

const ICI = path.dirname(fileURLToPath(import.meta.url));
const SCRIPT = fs.readFileSync(path.join(ICI, 'configuration.js'), 'utf-8');
const PAQUET = 'picosoft.biz.arcep.domain.';
const CLIENT_KC = '877b2935-a021-4a92-8797-138f0a8590f6';
const TYPES = ['Implantation', 'Installateur', 'Aeronef', 'Navire', 'Declaratif'];

// ------------------------------------------------------------- etat initial

function etatInitial({ declaratifExistant = false, rolesManquants = [] } = {}) {
  const s = {
    suivant: 200, classes: [], evenements: [], modeles: [], ressources: {}, sequences: [], cmis: [],
    parametres: [], roles: [], groupes: [], ecritures: 0
  };
  const nouvelId = () => ++s.suivant;
  const cmis14 = { id: 14, name: 'DemandeReseau', pathFM: "/documentLibrary/Drrrs/DemandeReseau/${.now?string('yyyy')}/${reference}", type: 'cm:folder' };
  s.cmis.push(cmis14);
  const classe = (id, pkg, X, extra = {}) => s.classes.push(Object.assign({
    id, classe: PAQUET + pkg + '.Demande' + X, simpleName: 'Demande' + X, label: 'Demande' + X,
    tableName: 'drrrs.Demande' + X, fwProcess: 'process' + X, sequenceNameFM: 'seq_demande_' + pkg.slice(0, 8),
    cmisClassificationTempateDTO: null
  }, extra));
  classe(45, 'reseau', 'Reseau', { sequenceNameFM: 'seq_demande_reseau', cmisClassificationTempateDTO: cmis14 });
  classe(46, 'ussd', 'Ussd');
  classe(48, 'pq', 'Pq');
  s.sequences.push({ id: 1, name: 'seq_demande_reseau', format: '{counter:4}-{date:dd-MM-yyyy}', checkDigit: false });

  // Les modeles deja au kernel : ceux du Reseau, de la Numerotation et l'ordre de recette commun.
  for (const [id, nom] of [[33, 'DechargeReseau'], [34, 'RapportTechniqueReseau'], [36, 'FicheFacturationReseau'],
    [38, 'RapportTechniqueUssd'], [46, 'RapportTechniquePq'], [68, 'OrdreRecetteDrrrs']]) {
    s.modeles.push({ id, templatename: nom, code: '<?xml version="1.0"?><jasperReport name="' + nom + '"/>', validFromDate: '2026-10-01' });
  }
  s.ressources[33] = ['arcepLogo', 'RGUTJ', 'logo-arcep-1'].map((n, i) => ({ name: n, fileType: 'png', fileContent: Buffer.from('image-' + i).toString('base64') }));
  s.notifications = [17, 24, 25, 26, 27, 28, 29, 30, 31];

  const evt = (classeId, nom, liens = {}) => s.evenements.push({
    id: nouvelId(), classesId: classeId, classes: { id: classeId }, className: s.classes.find(c => c.id === classeId).simpleName,
    alias: nom, evtName: nom, enabled: false, publicEvent: false, comment: null,
    reportTemplate: (liens.rapport || []).map(id => ({ id })), notificationTemplates: (liens.notif || []).map(id => ({ id })),
    emailTemplates: [], fctCallTemplate: [], sysdateCreated: '2026-10-01T00:00:00Z', syscreatedBy: 'chef.centre'
  });
  const notif = { DepotReseauNotif: 25, NumeriserReseauNotif: 24, OrientationDossierNotif: 26, EducationDossierNotif: 27,
    ValidationDossierNotif: 28, ComptabilisationDossierNotif: 29, SignatureDossierNotif: 30, SignaturePresidenceNotif: 31,
    AssignementEmployeeNotif: 17 };
  for (const [nom, id] of Object.entries(notif)) { evt(45, nom, { notif: [id] }); }
  evt(45, 'DechargeReseau', { rapport: [33] });
  evt(45, 'RapportTechniqueReseau', { rapport: [34] });
  evt(45, 'FicheFacturationReseau', { rapport: [36] });
  evt(45, 'OrdreRecetteReseau', { rapport: [68] });
  evt(46, 'RapportTechniqueUssd', { rapport: [38] });
  evt(48, 'RapportTechniquePq', { rapport: [46] });

  if (declaratifExistant) {
    // Une classe nue, telle que l'aurait laissee un ancien initClassDemandeDeclaratif.
    classe(30, 'declaratif', 'Declaratif', { fwProcess: null, sequenceNameFM: 'seq_declaratif', tableName: 'drrrs.demande_declaratif' });
    s.sequences.push({ id: 2, name: 'seq_declaratif', format: '{counter}', checkDigit: false });
  }

  // Le referentiel tel que lu le 23/10/2026.
  let pid = 0;
  for (const [cle, v] of [['USSD', '50000'], ['MMSI', '50000'], ['PQ', '50000'], ['NUMEROCOURT', '50000'],
    ['NUMEROCOURTURGENCE', '50000'], ['ISPC', '50000']]) {
    s.parametres.push({ id: 9 + pid++, type: 'FRAIS_DOSSIER_DRRRS', cle, valeur: v, description: '', ordre: null });
  }
  s.parametres.push({ id: 15, type: 'CODE_COMPTABLE', cle: 'FRAIS_DOSSIER_DRRRS', valeur: '24', description: '', ordre: null });

  // Keycloak : les roles du Reseau, et ceux des cinq types, moins ceux que l'essai veut absents.
  const noms = ['reseau_can_create_reseau', 'reseau_can_edit_reseau', 'reseau_can_read_reseau',
    'can_access_menu_drrrs_reseauprivee', 'can_access_section_menu_drrrs_reseauinfra', 'can_access_section_menu_drrrs_frequences',
    'can_access_menu_drrrs_etablissementradio', 'can_access_menu_drrrs_installateur', 'can_access_menu_drrrs_aeronef',
    'can_access_menu_drrrs_navire', 'can_access_menu_drrrs_sva'];
  for (const r of ['implantation', 'installateur', 'aeronef', 'navire', 'declaratif']) {
    for (const a of ['create', 'edit', 'read']) { noms.push(r + '_can_' + a + '_' + r); }
  }
  s.roles = noms.filter(n => !rolesManquants.includes(n)).map((n, i) => ({ id: 'r' + i, name: n }));
  const groupe = (id, name, roles) => s.groupes.push({ id, name, subGroups: [], roles: roles.slice() });
  groupe('g-rec', 'Reception', ['reseau_can_create_reseau', 'reseau_can_edit_reseau', 'reseau_can_read_reseau', 'can_access_menu_drrrs_reseauprivee', 'can_access_section_menu_drrrs_reseauinfra']);
  groupe('g-tech', 'ServiceTechnique', ['reseau_can_edit_reseau', 'reseau_can_read_reseau', 'can_access_menu_drrrs_reseauprivee']);
  groupe('g-compta', 'Comptabilite', ['reseau_can_edit_reseau', 'reseau_can_read_reseau', 'can_access_menu_drrrs_reseauprivee']);
  groupe('g-dc', 'DirectionCommerce', ['reseau_can_edit_reseau', 'reseau_can_read_reseau', 'can_access_menu_drrrs_reseauprivee']);
  groupe('g-chef', 'ChefCentre', ['can_access_menu_drrrs_reseauprivee']);
  groupe('g-num', 'Numerotation', ['can_access_menu_drrrs_reseauprivee']);
  groupe('g-autre', 'Juridique', []);
  s.nouvelId = nouvelId;
  return s;
}

// ------------------------------------------------------------- faux kernel

function fauxKernel(s) {
  const json = (status, corps) => ({ ok: status >= 200 && status < 300, status,
    text: async () => (corps === undefined ? '' : JSON.stringify(corps)) });
  const page = lignes => ({ content: lignes, last: true, totalPages: 1 });
  const sansListes = e => { const c = { ...e }; for (const k of ['reportTemplate', 'notificationTemplates', 'emailTemplates', 'fctCallTemplate']) delete c[k]; return c; };
  const aujourdhui = new Date().toISOString().slice(0, 10);

  return async function fetch(url, opts = {}) {
    const methode = (opts.method || 'GET').toUpperCase();
    const u = new URL(url);
    if (u.host === '127.0.0.1:8765') {
      const m = u.pathname.match(/^\/(jasper|kernel)\/(.+)$/);
      const fichier = m && path.join(ICI, '..', m[1] === 'jasper' ? 'jasper' : 'kernel', m[2]);
      if (!fichier || !fs.existsSync(fichier)) { return json(404); }
      const texte = fs.readFileSync(fichier, 'utf-8');
      return { ok: true, status: 200, text: async () => texte };
    }
    if (!String((opts.headers || {}).Authorization || '').startsWith('Bearer ')) { return json(401, { title: 'Unauthorized' }); }
    if (methode !== 'GET') { s.ecritures++; }
    const corps = typeof opts.body === 'string' ? JSON.parse(opts.body) : opts.body;
    const p = u.pathname.replace('/mskernel/api/', 'K/').replace('/referentiel/api/', 'R/');
    const q = u.searchParams;
    let m;

    // --- classes ACL
    if (methode === 'GET' && p === 'K/acl-class') { return json(200, page(s.classes.map(c => ({ ...c })))); }
    if (methode === 'GET' && (m = p.match(/^K\/acl-classe?s?\/(\d+)$/))) {
      const c = s.classes.find(x => x.id === +m[1]); return c ? json(200, { ...c }) : json(404);
    }
    if (methode === 'PUT' && p === 'K/acl-class') {
      const i = s.classes.findIndex(x => x.id === corps.id); if (i < 0) return json(400, { title: 'classe inconnue' });
      if (corps.cmisClassificationTempateDTO && !s.cmis.some(t => t.id === corps.cmisClassificationTempateDTO.id)) return json(400, { title: 'cmis inconnu' });
      s.classes[i] = { ...corps }; return json(200, s.classes[i]);
    }
    if (methode === 'POST' && (m = p.match(/^K\/clone-acl-class\/(\d+)$/))) {
      const src = s.classes.find(x => x.id === +m[1]);
      if (!src || !q.get('name') || !q.get('classe') || !q.get('label')) return json(400, { title: 'parametres' });
      if (s.classes.some(x => x.classe === q.get('classe'))) return json(400, { title: 'Valeur deja existante' });
      const id = s.classes.reduce((a, x) => Math.max(a, x.id), 0) + 1;
      const c = { ...src, id, classe: q.get('classe'), simpleName: q.get('name'), label: q.get('label'),
        fwProcess: q.get('name'), cmisClassificationTempateDTO: null };
      s.classes.push(c);
      for (const e of s.evenements.filter(x => x.classesId === src.id)) {
        s.evenements.push({ ...e, id: s.nouvelId(), classesId: id, classes: { id }, reportTemplate: [], notificationTemplates: [] });
      }
      return json(200, { aclClass: { ...c } });
    }

    // --- evenements
    if (methode === 'GET' && p === 'K/ref-event-types') {
      const filtre = q.get('classesId.equals');
      return json(200, s.evenements.filter(e => !filtre || e.classesId === +filtre).map(sansListes));
    }
    if (methode === 'GET' && (m = p.match(/^K\/ref-event-types\/(\d+)$/))) {
      const e = s.evenements.find(x => x.id === +m[1]); return e ? json(200, structuredClone(e)) : json(404);
    }
    if ((methode === 'PUT' || methode === 'POST') && p === 'K/ref-event-types') {
      for (const r of corps.reportTemplate || []) if (!s.modeles.some(t => t.id === r.id)) return json(400, { title: 'modele inconnu ' + r.id });
      for (const r of corps.notificationTemplates || []) if (!s.notifications.includes(r.id)) return json(400, { title: 'notification inconnue ' + r.id });
      const idCl = corps.classesId ?? corps.classes?.id;
      if (!s.classes.some(c => c.id === idCl)) return json(400, { title: 'classe inconnue' });
      if (methode === 'PUT') {
        const i = s.evenements.findIndex(x => x.id === corps.id); if (i < 0) return json(405);
        s.evenements[i] = { ...structuredClone(corps), classesId: idCl, classes: { id: idCl } }; return json(200, s.evenements[i]);
      }
      if (corps.id) return json(400, { title: 'un nouvel evenement ne peut pas avoir d\'id' });
      const e = { ...structuredClone(corps), id: s.nouvelId(), classesId: idCl, classes: { id: idCl } };
      s.evenements.push(e); return json(201, e);
    }

    // --- modeles Jasper et images
    if (methode === 'GET' && p === 'K/jrxmlTemplates') { return json(200, page(s.modeles.map(t => ({ id: t.id, templatename: t.templatename, validFromDate: t.validFromDate })))); }
    if (methode === 'POST' && p === 'K/jrxmlTemplateExecuteUpdating') {
      if (s.modeles.some(t => t.templatename === corps.templatename)) return json(400, { title: 'template name already exist' });
      if (!corps.code || corps.outputFormat !== 'PDF' || corps.moduleUIName !== 'drrrs' || corps.moduleUIId !== 5) return json(400, { title: 'champs' });
      if (corps.templatename.length > 40) return json(400, { title: 'nom trop long' });
      if (corps.validFromDate > aujourdhui) return json(400, { title: 'date future' });
      const t = { id: s.nouvelId(), templatename: corps.templatename, code: corps.code, validFromDate: corps.validFromDate, comment: corps.comment };
      s.modeles.push(t); return json(200, { ...t });
    }
    if (methode === 'GET' && (m = p.match(/^K\/jrxmlTemplateExecute\/(\d+)$/))) {
      const t = s.modeles.find(x => x.id === +m[1]); return t ? json(200, { ...t }) : json(404);
    }
    if (methode === 'GET' && p === 'K/get-all-resources') { return json(200, s.ressources[+q.get('templateId')] || []); }
    if (methode === 'POST' && p === 'K/create-file') {
      const id = +corps.get('templateId'); const f = corps.get('file');
      if (!s.modeles.some(t => t.id === id) || !f || !corps.get('name')) return json(400, { title: 'create-file' });
      const contenu = Buffer.from(await f.arrayBuffer()).toString('base64');
      (s.ressources[id] = s.ressources[id] || []).push({ name: corps.get('name'), fileType: 'png', fileContent: contenu });
      return json(200, {});
    }

    // --- sequences et CMIS
    if (methode === 'GET' && p === 'K/ref-sequence-formats') { return json(200, s.sequences.map(x => ({ ...x }))); }
    if (methode === 'POST' && p === 'K/ref-sequence-formats') {
      if (corps.name.length > 20 || s.sequences.some(x => x.name === corps.name)) return json(400, { title: 'Violation d’intégrité des données' });
      const x = { ...corps, id: s.nouvelId() }; s.sequences.push(x); return json(201, x);
    }
    if (methode === 'GET' && p === 'K/cmis-classification-tempates') { return json(200, page(s.cmis.map(x => ({ ...x })))); }
    if (methode === 'POST' && p === 'K/cmis-classification-tempate') {
      if (corps.id) return json(400, { title: 'id' });
      const x = { ...corps, id: s.nouvelId() }; s.cmis.push(x); return json(201, x);
    }

    // --- Keycloak
    if (methode === 'GET' && p === 'K/keycloak/roles') { return json(200, s.roles.map(r => ({ ...r }))); }
    if (methode === 'GET' && p === 'K/keycloak/groupss') { return json(200, s.groupes.map(g => ({ id: g.id, name: g.name, subGroups: [] }))); }
    if (methode === 'GET' && (m = p.match(/^K\/keycloak\/groups\/([^/]+)\/roles-by-id$/))) {
      const g = s.groupes.find(x => x.id === decodeURIComponent(m[1]));
      return g ? json(200, g.roles.map(n => ({ id: (s.roles.find(r => r.name === n) || {}).id, name: n }))) : json(404);
    }
    if (methode === 'POST' && (m = p.match(/^K\/keycloak\/groups\/([^/]+)\/role-mappings\/clients\/([^/]+)$/))) {
      const g = s.groupes.find(x => x.id === decodeURIComponent(m[1]));
      if (!g || m[2] !== CLIENT_KC) return json(404);
      for (const r of corps) { if (!s.roles.some(x => x.id === r.id && x.name === r.name)) return json(400, { title: 'role inconnu' }); }
      for (const r of corps) { if (!g.roles.includes(r.name)) g.roles.push(r.name); }
      return json(204);
    }

    // --- referentiel
    if (methode === 'GET' && p === 'R/parametres') {
      return json(200, page(s.parametres.filter(x => (!q.get('type.equals') || x.type === q.get('type.equals'))
        && (!q.get('cle.equals') || x.cle === q.get('cle.equals')))));
    }
    if (methode === 'POST' && p === 'R/parametres') {
      if (corps.id || !corps.type || !corps.cle || corps.valeur === undefined) return json(400, { title: 'parametre' });
      if (s.parametres.some(x => x.type === corps.type && x.cle === corps.cle)) return json(400, { title: 'doublon' });
      const x = { ...corps, id: s.nouvelId() }; s.parametres.push(x); return json(201, x);
    }
    if (methode === 'PUT' && (m = p.match(/^R\/parametres\/(\d+)$/))) {
      const i = s.parametres.findIndex(x => x.id === +m[1]); if (i < 0) return json(404);
      s.parametres[i] = { ...corps }; return json(200, s.parametres[i]);
    }
    return json(404, { title: 'route inconnue ' + methode + ' ' + p });
  };
}

// ------------------------------------------------------------------ essais

function charger(s) {
  globalThis.window = globalThis;
  globalThis.document = { cookie: 'langue=fr; token=' + encodeURIComponent('Bearer jeton-essai') };
  globalThis.fetch = fauxKernel(s);
  const silence = console.log;
  console.log = () => {};
  const message = (0, eval)(SCRIPT);
  console.log = silence;
  assert.match(message, /kcfg charge/);
  return globalThis.kcfg;
}

async function silencieux(f) {
  const l = console.log; console.log = () => {};
  try { return await f(); } finally { console.log = l; }
}

async function scenario(titre, options) {
  const s = etatInitial(options);
  const kcfg = charger(s);
  const etapes = ['classes', 'modeles', 'liens', 'referentiel', 'roles'];
  const journal = [];

  // 1. l'inventaire et les simulations n'ecrivent rien
  journal.push(await silencieux(() => kcfg.inventaire()));
  const avant = JSON.stringify(s);
  for (const e of etapes) { journal.push(await silencieux(() => kcfg[e]({ simuler: true }))); }
  journal.push(await silencieux(() => kcfg.codesComptables({ REDEVANCE_NAVIRE: '71' }, { simuler: true })));
  assert.equal(JSON.stringify(s), avant, 'une simulation a ecrit');
  for (const t of journal) { assert.doesNotMatch(t, /ARRET/, 'simulation interrompue :\n' + t); }

  // 2. pour de bon
  for (const e of etapes) {
    const t = await silencieux(() => kcfg[e]());
    journal.push(t);
    assert.doesNotMatch(t, /ARRET|ERREUR/, e + ' :\n' + t);
  }
  const codes = await silencieux(() => kcfg.codesComptables({ REDEVANCE_NAVIRE: '71', CONTREPARTIE_DECLARATIF: '72' }));
  assert.doesNotMatch(codes, /ARRET|ERREUR/, codes);

  // 3. les roles absents de Keycloak sont signales ; l'utilisateur les cree, on relance
  if (options.rolesManquants && options.rolesManquants.length) {
    const t = journal[journal.length - 1];
    for (const r of options.rolesManquants) { assert.match(t, new RegExp(r), 'role absent non signale : ' + r); }
    for (const r of options.rolesManquants) { s.roles.push({ id: 'n-' + r, name: r }); }
    const t2 = await silencieux(() => kcfg.roles());
    assert.doesNotMatch(t2, /ARRET|ERREUR|ABSENTS/, t2);
  }

  // 4. verification : aucun ecart
  const v = await silencieux(() => kcfg.verifier());
  assert.match(v, /AUCUN ECART/, v);
  assert.match(v, /classes en ordre 5\/5, evenements 65\/65, liens 67\/67, modeles 25\/25, parametres 31\/31/, v);

  // 5. ce qui a ete cree, en detail
  for (const X of TYPES) {
    const c = s.classes.find(x => x.classe.endsWith('.Demande' + X));
    assert.ok(c, 'classe Demande' + X);
    assert.equal(c.fwProcess, 'process' + X);
    assert.ok(c.cmisClassificationTempateDTO && c.cmisClassificationTempateDTO.name === 'Demande' + X, 'CMIS ' + X);
    assert.ok(c.cmisClassificationTempateDTO.pathFM.includes('/Demande' + X + '/'), 'chemin CMIS ' + X);
    assert.ok(c.sequenceNameFM && c.sequenceNameFM.length <= 20 && c.sequenceNameFM !== 'seq_demande_reseau', 'sequence ' + X);
    assert.notEqual(c.tableName, 'drrrs.DemandeReseau', 'table ' + X);
    const evs = s.evenements.filter(e => e.classesId === c.id);
    assert.equal(evs.length, 13, 'evenements de Demande' + X + ' : ' + evs.map(e => e.evtName).join(','));
    assert.ok(evs.every(e => e.className === 'Demande' + X && e.alias === e.evtName), 'noms des evenements ' + X);
    const lien = n => (evs.find(e => e.evtName === n).reportTemplate || []).map(r => s.modeles.find(t => t.id === r.id).templatename).join();
    assert.equal(lien('Decharge' + X), 'Decharge' + X);
    assert.equal(lien('OrdreRecette' + X), 'OrdreRecetteDrrrsTousTypes');
    assert.deepEqual(evs.find(e => e.evtName === 'Depot' + X + 'Notif').notificationTemplates.map(r => r.id), [25]);
    assert.deepEqual(evs.find(e => e.evtName === 'AssignementEmployeeNotif').notificationTemplates.map(r => r.id), [17]);
  }
  const reseau = s.evenements.filter(e => e.classesId === 45);
  assert.equal(reseau.length, 13);
  assert.ok(reseau.every(e => e.className === 'DemandeReseau'), 'la classe Reseau a ete touchee');
  const ussd = s.evenements.find(e => e.evtName === 'RapportTechniqueUssd');
  assert.equal(s.modeles.find(t => t.id === ussd.reportTemplate[0].id).templatename, 'RapportTechniqueUssdAttribution');
  const ordre = s.modeles.find(t => t.templatename === 'OrdreRecetteDrrrsTousTypes');
  assert.equal(ordre.code, fs.readFileSync(path.join(ICI, '..', 'jasper', 'OrdreRecetteDrrrs.jrxml'), 'utf-8'));
  assert.equal((s.ressources[ordre.id] || []).length, 3);
  assert.equal(s.parametres.find(x => x.type === 'REDEVANCE_DRRRS' && x.cle === 'NAVIRE').valeur, '700000');
  assert.equal(s.parametres.find(x => x.type === 'CODE_COMPTABLE' && x.cle === 'REDEVANCE_NAVIRE').valeur, '71');
  const rec = s.groupes.find(g => g.name === 'Reception').roles;
  assert.ok(rec.includes('declaratif_can_create_declaratif') && rec.includes('can_access_menu_drrrs_sva'));
  const tech = s.groupes.find(g => g.name === 'ServiceTechnique').roles;
  assert.ok(!tech.includes('navire_can_create_navire') && tech.includes('navire_can_edit_navire'));
  assert.ok(s.groupes.find(g => g.name === 'ChefCentre').roles.includes('can_access_section_menu_drrrs_frequences'));
  assert.deepEqual(s.groupes.find(g => g.name === 'Juridique').roles, []);

  // 6. idempotence : tout relancer n'ecrit plus rien
  const ecrites = s.ecritures;
  for (const e of etapes) { await silencieux(() => kcfg[e]()); }
  await silencieux(() => kcfg.codesComptables({ REDEVANCE_NAVIRE: '71', CONTREPARTIE_DECLARATIF: '72' }));
  assert.equal(s.ecritures, ecrites, 'une seconde passe a ecrit');

  // 7. un code comptable different n'est remplace que sur demande
  const diff = await silencieux(() => kcfg.codesComptables({ REDEVANCE_NAVIRE: '99' }));
  assert.match(diff, /AUTRE VALEUR/);
  assert.equal(s.parametres.find(x => x.cle === 'REDEVANCE_NAVIRE').valeur, '71');
  await silencieux(() => kcfg.codesComptables({ REDEVANCE_NAVIRE: '99' }, { remplacer: true }));
  assert.equal(s.parametres.find(x => x.cle === 'REDEVANCE_NAVIRE').valeur, '99');

  console.log('OK  ' + titre + ' : ' + ecrites + ' ecritures, puis aucune a la seconde passe');
  return journal;
}

const journal = await scenario('cinq classes a cloner (etat attendu au kernel)', { rolesManquants: ['can_access_menu_drrrs_sva', 'declaratif_can_create_declaratif'] });
await scenario('classe Declaratif deja presente, nue (ancien initClass)', { declaratifExistant: true });

// Sans jeton : arret net, sans ecriture.
{
  const s = etatInitial();
  const kcfg = charger(s);
  globalThis.document = { cookie: '' };
  let erreur = null;
  try { await silencieux(() => kcfg.inventaire()); } catch (e) { erreur = e; }
  assert.ok(erreur && /Aucun jeton/.test(erreur.message));
  assert.equal(s.ecritures, 0);
  console.log('OK  sans jeton : arret avant toute lecture');
}

// Jeton garde dans le stockage de la page, sans cookie (front du kernel) : il est trouve.
{
  const s = etatInitial();
  const kcfg = charger(s);
  globalThis.document = { cookie: 'langue=fr' };
  globalThis.localStorage = { length: 2, key: i => ['langue', 'jwt'][i],
    getItem: k => (k === 'jwt' ? '"eyJhbGciOi.eyJzdWIi.c2lnbmF0dXJl"' : 'fr') };
  try {
    const t = await silencieux(() => kcfg.inventaire());
    assert.match(t, /INVENTAIRE/);
  } finally {
    delete globalThis.localStorage;
  }
  console.log('OK  jeton du stockage de la page : inventaire lu sans cookie');
}

if (process.argv.includes('--journal')) { console.log(journal.join('\n\n')); }

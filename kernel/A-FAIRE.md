# Séance kernel : mise en service des cinq types refaits et du registre de numérotation

Préparé le 23/10/2026. Tout ce qui reste à faire **hors dépôt** pour mettre en service
l'Implantation de station, les Installateurs, l'Aéronef, le Navire et le Déclaratif (refaits sur le
Réseau du 21 au 23/10), ainsi que les quatre modèles du registre de numérotation (USSD et PQ, 21/10).
Le code est prêt : back `f78380d`, front `3f1b134`, tous deux sur master.

Outils de ce dossier :

| Fichier | Rôle | Écrit ? |
|---|---|---|
| `joignabilite.py` | ce qui répond : base, kernel, référentiel, passerelle, front et back locaux, serveur des modèles | non |
| `bpmn_deploye_vs_local.py` | dernière version déployée de chaque circuit, comparée à master | non |
| `servir.py` | sert `jasper/` et `kernel/` sur `127.0.0.1:8765` pour la page | non |
| `configuration.js` | toute la configuration du kernel, du référentiel et des rôles, étape par étape | oui, étape par étape |
| `essai_configuration.mjs` | banc d'essai de `configuration.js` contre un faux kernel en mémoire | non |

`node kernel/essai_configuration.mjs` rejoue toute la configuration contre un faux kernel qui
reproduit les comportements relevés les 05 et 16/10. Deux états de départ sont essayés : les cinq
classes à cloner, puis une classe déjà présente mais nue. Le banc vérifie que les simulations
n'écrivent rien, qu'il n'y a aucun écart à la fin et qu'une seconde passe n'écrit plus rien. À
relancer après toute modification du script.


## 1. Où on en est (relevé du 23/10)

- **Référentiel**, lu sans connexion par la passerelle, qui sert la lecture sans jeton :
  - `FRAIS_DOSSIER_DRRRS` n'a que les six clés de la Numérotation (ids 9 à 14, 50 000) ;
  - `REDEVANCE_DRRRS` et `CONTREPARTIE_DRRRS` sont vides ;
  - `CODE_COMPTABLE` n'a, pour la DRRRS, que `FRAIS_DOSSIER_DRRRS = 24`, valeur provisoire.
- **Kernel** : rien ne se lit sans jeton (401). L'inventaire se fait donc au début de la séance (A3).
- **Réseau interne** : la base `192.168.10.135` et les services `192.168.10.192` ne répondaient pas
  d'ici le 23/10. Il faut être sur le réseau de l'ARCEP, ou en VPN.
- **Dernier redémarrage du back** : le 16/10 à 15:53, sur `9832a63`. Depuis, seuls les cinq circuits
  refaits ont changé. Le contrôle A2 doit donc montrer ces cinq-là « différents » et les huit autres
  « identiques ».


## 2. Avant la séance

### Décisions à prendre

1. **Codes comptables**. Cinq clés de `CODE_COMPTABLE` sont lues par les services :
   `REDEVANCE_IMPLANTATION`, `REDEVANCE_INSTALLATEUR`, `REDEVANCE_NAVIRE`, `CONTREPARTIE_DECLARATIF` et
   `REDEVANCE_DECLARATIF`. Il faut demander les vrais codes à la comptabilité.
   - Sans eux, ne rien créer : la fiche et l'ordre de recette impriment « — » dans la colonne
     « Code nature ». C'est le comportement prévu, il ne bloque rien.
   - `FRAIS_DOSSIER_DRRRS = 24` reste provisoire, comme depuis le 16/10.
2. **Pièces jointes des cinq classes**.
   - Recommandé : celles du Réseau, comme pour la Numérotation (3 obligatoires + « Autres »).
     Le clonage de la classe 45 les recopie, il n'y a rien d'autre à faire.
   - Sinon, les pièces propres à chaque formulaire officiel, à définir ensuite dans
     `/administration/acl-classes`.
3. **Rôles Keycloak**. Toi seul peux créer un rôle (console Keycloak, realm ARCEP, client
   kernelClient) ; ni le front ni le kernel ne le permettent.
   - L'inventaire dira s'il en manque.
   - Le relevé du 02/10 montrait déjà les menus des cinq types, sauf peut-être
     `can_access_menu_drrrs_sva` (menu « Déclaration activités »).
   - Les rôles `<type>_can_create/edit/read_<type>` des cinq types sont exigés par leurs contrôleurs :
     sans eux, un dépôt ou l'ouverture d'un dossier répond 403.
   - Le 26/10, ces 15 rôles manquaient. `roles-keycloak.json` les crée en une seule fois dans la
     console Keycloak, par « Partial import » (Realm settings, menu Action) : cocher « Client roles »
     et, si une ressource existe déjà, « Skip ».

### Matériel

- Le réseau ARCEP (ou le VPN).
- Le front lancé depuis master : `npm run start:local` dans `arcep_front-main`.
- Chrome, et ta connexion en **chef.centre** : le 16/10, une autre session recevait 403 sur `PUT acl-class`.
- Dans `drrrs-back`, laisser tourner `python -I kernel/servir.py`.


## 3. Déroulé

### A. Contrôles, en lecture seule

**A1.** `python -I kernel/joignabilite.py`. Tout doit répondre, sauf le back local, qui n'est pas
encore relancé.

**A2.** `python -I kernel/bpmn_deploye_vs_local.py`. Résultat attendu :
- 8 circuits **IDENTIQUE** : processReseau, les six Numérotation et processStation ;
- 5 circuits **différents** : processImplantation, processInstallateur, processAeronef,
  processNavire et processDeclaratif.

Tout autre écart, ou une ligne « ATTENTION », veut dire que l'administrateur a modifié un circuit
dans l'éditeur du kernel. Dans ce cas, **on ne relance pas le back** : on reprend d'abord sa version
dans le dépôt. L'auto-déploiement l'écraserait sans bruit, comme le 28/09.

**A3.** Ouvrir la console du navigateur sur la page de l'application (connecté), puis taper :

```js
(0, eval)(await (await fetch('http://127.0.0.1:8765/kernel/configuration.js')).text())
await kcfg.inventaire()
```

L'inventaire indique ce qui existe et ce qui manque :
- la classe 45 et ses 13 événements, qui servent de modèle ;
- les cinq classes ;
- les 25 modèles Jasper ;
- les deux événements du registre ;
- les 31 paramètres et les codes comptables ;
- les rôles Keycloak, et ce que chaque groupe doit recevoir.

S'il manque des rôles dans Keycloak, tu les crées dans la console avant l'étape B6.

### B. Écritures, une étape à la fois

Chaque étape se lance d'abord en simulation, avec `{ simuler: true }` : la liste de ce qu'elle
ferait s'affiche, sans rien écrire. On la relance ensuite pour de bon, **après ton accord**.

Chaque étape :
- ne crée que ce qui manque ;
- s'arrête à la première erreur, qu'elle rapporte ;
- peut être relancée sans risque.

Le kernel ne sait ni modifier ni supprimer un modèle : un modèle créé par erreur resterait.
C'est pour cela que tout a été éprouvé sur le banc d'essai.

| Étape | Commande | Ce qu'elle fait |
|---|---|---|
| B1 | `await kcfg.classes()` | **Classe absente** : crée la séquence, clone la classe 45, puis corrige ce que le clonage garde du Réseau (`fwProcess`, table, séquence). Renomme les événements copiés (`DechargeReseau` → `Decharge<Type>`…) et crée le modèle de classement CMIS du type (copie du 14) : sans lui, les pièces jointes sont refusées. **Classe déjà là** : la complète (circuit, séquence, CMIS) et copie de la 45 les événements manquants. |
| B2 | `await kcfg.modeles()` | Crée les 25 modèles (PDF, module drrrs, valides depuis la veille, par marge de fuseau horaire). Recopie sur chacun les trois images du modèle 33 (`arcepLogo`, `RGUTJ`, `logo-arcep-1`). |
| B3 | `await kcfg.liens()` | Pour chacun des cinq types : les quatre événements de documents vers leurs modèles (`OrdreRecette<Type>` → `OrdreRecetteDrrrsTousTypes`), et les neuf notifications vers les mêmes modèles que le Réseau. Pour le registre : `RapportTechniqueUssd` → `RapportTechniqueUssdAttribution`, `RapportTechniquePq` → `RapportTechniquePqAttribution`. |
| B4 | `await kcfg.referentiel()` | Crée les 31 montants des annexes (tableau ci-dessous). Une valeur déjà présente et différente est signalée, jamais remplacée. |
| B5 | `await kcfg.codesComptables({ REDEVANCE_NAVIRE: '…', … })` | Seulement si la comptabilité a donné les codes. Un code déjà présent n'est remplacé qu'avec `{ remplacer: true }`. |
| B6 | `await kcfg.roles()` | Les rôles des cinq types, donnés aux groupes **qui ont ceux du Réseau** : create, edit ou read de `reseau_can_*`, et le menu `can_access_menu_drrrs_reseauprivee`, qui entraîne le menu et la section du type. Les rôles absents de Keycloak sont listés. |
| B7 | `await kcfg.verifier()` | Relit tout en lecture seule. Résultat attendu : « AUCUN ECART », avec classes 5/5, événements 65/65, liens 67/67, modèles 25/25 (code identique au fichier, trois images) et paramètres 31/31. |

**Ordre.** B3 a besoin de B1 et B2. B1, B2, B4 et B6 sont indépendantes.

**Pourquoi l'ancien ordre de recette reste.** `OrdreRecetteDrrrs` (id 68) reste relié aux sept
premiers types, dont les écrans le cherchent sous ce nom. Les cinq nouveaux écrans cherchent
`OrdreRecetteDrrrsTousTypes`.

### C. Redémarrage du back

1. Relancer **A2** juste avant : rien ne doit avoir bougé depuis.
2. Redémarrer le back dans IntelliJ, depuis master, avec le profil dev.
3. Relancer **A2** : les 13 circuits doivent être **IDENTIQUE**.
4. Au démarrage, Hibernate (`ddl-auto=update`) crée les colonnes nouvelles des cinq types et la
   table `registre_numerotation`.

Une précaution : le drrrs-back installé sur le serveur d'arcep-dev partage la base Flowable. S'il
redémarre avec d'anciens fichiers, il redéploie ses versions par-dessus les nôtres.

### D. Essais à l'écran, un dossier par type, jusqu'à la clôture

Le parcours est le même pour chaque type :
1. la Réception dépose ;
2. la Numérotation accepte : la décharge est produite ;
3. le Chef Centre oriente ;
4. l'Étude technique saisit sa conclusion : rapport et fiche sont produits à « Pour Validation » ;
5. le Chef Centre valide ;
6. la Comptabilité établit l'ordre de recette, produit à « Pour Validation » ;
7. le Chef Centre valide ;
8. le signataire génère l'autorisation (pour le Déclaratif, le certificat d'enregistrement) ;
9. le dossier est clôturé.

| Type | Montants attendus sur la fiche et l'ordre de recette |
|---|---|
| Implantation | 100 000 (étude du dossier) + 500 000 (redevance d'implantation) = **600 000** |
| Installateurs | installateur seul : 100 000 + 2 000 000 = **2 100 000** ; sous-distributeur seul : 50 000 + 150 000 = **200 000** ; installateur + distributeur : 100 000 + 2 000 000 + 1 000 000 = **3 100 000** |
| Aéronef | **200 000** (forfait, sans redevance) |
| Navire | 200 000 + 700 000 (redevance annuelle) = **900 000** ; poser la station sur la carte (rubrique 5.1) remplit aussi la province, la localité et le quartier |
| Déclaratif | fournisseur de SVA : 300 000 + 500 000 (contrepartie) = **800 000** ; kiosque : 5 000 + 25 000 = **30 000** ; station radio temporaire : **100 000** |

Pour chaque type, vérifier aussi :
- la décharge à l'« Accepter » de la Numérotation ;
- les notifications à l'entrée de chaque étape (cloche, catégorie DRRRS) ;
- l'ajustement des frais à l'Étude, avec le rôle `particulier_frais_facturation` ;
- le numéro de l'autorisation.

**Registre de numérotation** : faire passer un dossier USSD par l'Étude, codes attribués saisis.
Le rapport doit sortir sous `RapportTechniqueUssdAttribution`, et la décision se générer avec
`AttestationUssdAttribution`. Même chose pour le PQ (blocs).


## 4. Valeurs de référence

### Classes ACL (copies de la 45)

| Classe | Circuit (`fwProcess`) | Séquence (≤ 20 caractères) | Chemin CMIS |
|---|---|---|---|
| `picosoft.biz.arcep.domain.implantation.DemandeImplantation` | processImplantation | seq_demande_implant | `/documentLibrary/Drrrs/DemandeImplantation/…` |
| `picosoft.biz.arcep.domain.installateur.DemandeInstallateur` | processInstallateur | seq_demande_install | `/documentLibrary/Drrrs/DemandeInstallateur/…` |
| `picosoft.biz.arcep.domain.aeronef.DemandeAeronef` | processAeronef | seq_demande_aeronef | `/documentLibrary/Drrrs/DemandeAeronef/…` |
| `picosoft.biz.arcep.domain.navire.DemandeNavire` | processNavire | seq_demande_navire | `/documentLibrary/Drrrs/DemandeNavire/…` |
| `picosoft.biz.arcep.domain.declaratif.DemandeDeclaratif` | processDeclaratif | seq_demande_declar | `/documentLibrary/Drrrs/DemandeDeclaratif/…` |

La table de chaque classe s'appelle `drrrs.Demande<Type>`. Une classe déjà présente garde sa table et sa séquence.

### Événements de chaque classe (13)

| Événement | Lien |
|---|---|
| `Depot<Type>Notif`, `Numeriser<Type>Notif` | notifications 25 et 24, comme le Réseau |
| `OrientationDossierNotif`, `EducationDossierNotif`, `ValidationDossierNotif`, `ComptabilisationDossierNotif`, `SignatureDossierNotif`, `SignaturePresidenceNotif`, `AssignementEmployeeNotif` | notifications 26, 27, 28, 29, 30, 31 et 17, comme le Réseau |
| `Decharge<Type>`, `RapportTechnique<Type>`, `FicheFacturation<Type>` | le modèle du même nom |
| `OrdreRecette<Type>` | `OrdreRecetteDrrrsTousTypes` |

### Modèles Jasper (25)

- **Vingt modèles**, `Decharge`, `RapportTechnique`, `FicheFacturation` et `Attestation`, pour
  chacun des types Implantation, Installateur, Aeronef, Navire et Declaratif. Chacun porte le nom de
  son fichier de `jasper/` : `DechargeImplantation.jrxml`, etc.
- **Cinq modèles** sous un nouveau nom, parce que le kernel refuse de mettre à jour un modèle :

| Nom au kernel | Fichier |
|---|---|
| `OrdreRecetteDrrrsTousTypes` | `OrdreRecetteDrrrs.jrxml` |
| `RapportTechniqueUssdAttribution` | `RapportTechniqueUssd.jrxml` |
| `AttestationUssdAttribution` | `AttestationUssd.jrxml` |
| `RapportTechniquePqAttribution` | `RapportTechniquePq.jrxml` |
| `AttestationPqAttribution` | `AttestationPq.jrxml` |

Les `Attestation<Type>` ne sont reliées à aucun événement : l'écran du dossier les appelle par leur
nom.

### Référentiel (31 paramètres)

| Type de paramètre | Clé | Valeur |
|---|---|---|
| FRAIS_DOSSIER_DRRRS | IMPLANTATION | 100 000 |
| REDEVANCE_DRRRS | IMPLANTATION | 500 000 |
| FRAIS_DOSSIER_DRRRS | INSTALLATEUR_DISTRIBUTEUR | 100 000 |
| FRAIS_DOSSIER_DRRRS | SOUS_DISTRIBUTEUR | 50 000 |
| REDEVANCE_DRRRS | INSTALLATEUR | 2 000 000 |
| REDEVANCE_DRRRS | DISTRIBUTEUR | 1 000 000 |
| REDEVANCE_DRRRS | SOUS_DISTRIBUTEUR | 150 000 |
| FRAIS_DOSSIER_DRRRS | AERONEF | 200 000 |
| FRAIS_DOSSIER_DRRRS | NAVIRE | 200 000 |
| REDEVANCE_DRRRS | NAVIRE | 700 000 |

Déclaratif, une clé `DECLARATIF_<catégorie>` par poste :

| Catégorie | FRAIS_DOSSIER_DRRRS | CONTREPARTIE_DRRRS | REDEVANCE_DRRRS |
|---|---|---|---|
| FOURNISSEUR_SVA, OPERATEUR_DONNEES, FOURNISSEUR_INTERNET, SUPPORT_TRANSMISSION | 300 000 | 500 000 | — |
| DISTRIBUTEUR_SERVICES | 100 000 | 500 000 | — |
| KIOSQUE | 5 000 | — | 25 000 |
| CYBERCAFE | 10 000 | — | 100 000 |
| TERMINAL_GMPCS | 10 000 | — | 50 000 |
| APPAREIL_RADIOELECTRIQUE | 100 000 | — | 500 000 |
| STATION_RADIO_TEMPORAIRE, PLATEFORME_DIFFUSION, PASSERELLE_SERVICES | 100 000 | — | — |

Les contributions en pourcentage du chiffre d'affaires restent hors dossier.

### Rôles Keycloak (client kernelClient)

- `<type>_can_create_<type>`, `<type>_can_edit_<type>` et `<type>_can_read_<type>`, pour
  implantation, installateur, aeronef, navire et declaratif.
- Les menus :
  - `can_access_menu_drrrs_etablissementradio` (Implantation) ;
  - `can_access_menu_drrrs_installateur` ;
  - `can_access_menu_drrrs_aeronef` ;
  - `can_access_menu_drrrs_navire` ;
  - `can_access_menu_drrrs_sva` (Déclaratif).
- Les sections : `can_access_section_menu_drrrs_reseauinfra` et
  `can_access_section_menu_drrrs_frequences`.
- Les rôles d'écran sont communs à tous les types et déjà attribués : `role_agent_reception`,
  `role_agent_numerotation`, `can_scan_files`, `can_generate_signed_attestation`,
  `particulier_frais_facturation`…


## 5. Pièges connus

- **Modèles Jasper.** Le kernel refuse de les modifier (erreur 500) et de les supprimer (violation
  d'intégrité). Une nouvelle version entre sous un nouveau nom.
  - Le code d'un modèle se relit par `jrxmlTemplateExecute/{id}`, pas par la liste.
  - Une date de validité dans le futur rend le modèle inactif : c'est arrivé le 30/09, avec 2027.
- **Clonage d'une classe.** Il met le nom dans `fwProcess`, garde la table et la séquence du Réseau,
  copie les événements sans leurs liens, et ne pose aucun modèle CMIS. B1 corrige les quatre points.
- **Événements.** `PUT ref-event-types/{id}` répond 405 : on modifie par `PUT ref-event-types`, sur
  l'objet complet.
- **Base verrouillée.** Si le kernel répond 500 sur des écritures qui marchaient, chercher une
  transaction restée ouverte (`pg_stat_activity`, « idle in transaction ») : un INSERT non validé
  dans `kernel.k_e_pb_event_types` a bloqué la table le 01/10.
- **Notifications.** Elles expirent au bout d'environ trois jours : ne pas conclure trop vite qu'il
  n'y en a pas eu.
- **BPMN.** L'auto-déploiement écrase sans bruit une version posée par l'administrateur, d'où A2,
  avant et après le redémarrage.


## 6. À faire valider par le métier, après les essais

- **Les autorisations**, pour chaque type (sections de `jasper/README.md`) : titres, formats des
  numéros (`AUT/AER`, `AUT/NAV`, `CE/RD`…), textes juridiques et durées de validité.
- **Le Déclaratif** : les libellés courts des douze catégories.
- **La facturation** : les codes comptables, et `FRAIS_DOSSIER_DRRRS = 24`, qui est provisoire.
- **Les pièces jointes** propres à chaque formulaire, si l'on ne garde pas celles du Réseau.

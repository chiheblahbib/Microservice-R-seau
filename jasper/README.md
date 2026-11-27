# Modèles Jasper du dossier Réseau (DRRRS)

Modèles JasperReports 6.21.2 du circuit `processReseau`. Ils reprennent le style et les conventions
des modèles ASI du kernel (`création des doc/attestation asi.txt` et `déchageAsi.txt`) :

- en-tête : logo ARCEP à gauche, armoiries de la République à droite, liseré vert / jaune / bleu ;
- bandeaux de section gris ;
- lignes libellé | valeur cadrées `#BFC9D1`, en Arial ;
- en bas de dernière page : QR code avec le petit logo au centre, « Signature Electronique Unique »,
  liseré et adresse.

Le fichier `déchageAsi.txt` fourni (et sa copie `rapport technique asi.txt`) contient en réalité le
**rapport technique** ASI. La décharge Réseau reprend donc les rubriques de la décharge ASI du kernel
(modèle `Decharge`, lu sur ARCEP-DEV le 25/09/2026), dans ce même style.

| Fichier | Nom du modèle au kernel | Document | Généré |
|---|---|---|---|
| `DechargeReseau.jrxml` | `DechargeReseau` | Accusé de réception de la demande | à la **Numérotation**, sur « Accepter » (comme l'ASI) |
| `RapportTechniqueReseau.jrxml` | `RapportTechniqueReseau` | Rapport technique | par l'**événement** du même nom, sur « Pour Validation » de l'**Étude Technique** |
| `FicheFacturationReseau.jrxml` | `FicheFacturationReseau` | Fiche de facturation (frais de dossier) | par l'**événement** du même nom, sur « Pour Validation » d'**Établir l'Ordre de Recette** |
| `AttestationReseau.jrxml` | `AttestationReseau` | Autorisation d'établissement et d'exploitation d'un réseau privé, certificat d'une page | aux signatures (Président, visa du Secrétaire Exécutif) |
| `AutorisationReseauPrive.jrxml` | `AutorisationReseauPrive` | Variante : l'acte réglementaire complet (18 articles et son annexe, 3 pages), sur le modèle de l'acte 004/AUT/RP/ARCEP/2024 | au choix du métier |

## Déclaration dans le kernel (Paramétrage Jasper)

Pour chaque modèle :

- **Nom** : celui du tableau (40 caractères au plus).
- **Format de sortie** : PDF.
- **Code** : tout le contenu du fichier `.jrxml`.
- **Ressources**, sauf pour `AutorisationReseauPrive` : joindre les trois images de `ressources/`,
  qui sont celles des modèles ASI. Le nom de chaque ressource doit être exactement celui du
  paramètre : `arcepLogo`, `RGUTJ`, `logo-arcep-1`. Les modèles les reçoivent en `java.io.InputStream`,
  comme l'ASI. Une image absente laisse sa place vide sans faire échouer le rapport.
- `AutorisationReseauPrive` n'a besoin d'aucune ressource : son logo et son filigrane sont intégrés.

Sur ARCEP-DEV, les trois premiers modèles sont déclarés sous les id 33, 34 et 35. Leur code
est celui de ce dossier, recopié le 30/09/2026. `FicheFacturationReseau` y est déclaré
depuis le 01/10/2026, avec les mêmes ressources.

Les modèles des cinq types refaits sur le Réseau (Implantation, Installateurs, Aéronef, Navire,
Déclaratif), l'ordre de recette `OrdreRecetteDrrrsTousTypes` et les quatre modèles du registre
de numérotation restent à déclarer (23/10/2026). La séance est préparée dans `../kernel/A-FAIRE.md` :
le script `../kernel/configuration.js` crée modèles, images, événements, paramètres et rôles,
étape par étape.

## Données attendues

La racine du JSON est le dossier : `DemandeReseauOutputDTO`, tel que le moteur le pose dans la
variable Flowable `data`, ou tel que le front l'envoie à `jrxmlTemplateTest`. Aucun champ n'est
obligatoire ; un champ absent s'imprime « — » ou laisse la ligne vide.

| Donnée | Chemin JSON | Décharge | Rapport | Attestation |
|---|---|---|---|---|
| Référence du dossier | `reference` | ✓ | ✓ | ✓ (QR) |
| Date et heure de réception | `sendedDate`, sinon `createdDate` | ✓ | | |
| Titulaire, RCCM, adresse, téléphone | `client.company` / `clientName`, `tradeRegisterNumber`, `address`, `phone` | ✓ | ✓ | ✓ |
| Demandeur, qualité, nationalité, e-mail | `applicant.applicantName`, `qualification`, `nationalityComplet`, `email` | ✓ | | ✓ |
| Nature du réseau / de la demande | `natureReseau`, `natureDemande`, `referenceAutorisationAnterieure` | ✓ | ✓ | ✓ |
| Types, services, sites, liaisons | `typesReseau[]`, `services[]`, `sites[]`, `liaisons[]` | types, services, sites | ✓ | ✓ |
| Frais de dossier | `fraisDossier`, `deviseFrais` | ✓ | | |
| Pièces reçues / manquantes | `labelsPostAttachments`, `labelsMissingPostAttachments` | ✓ | | |
| Agent récepteur | `agentDecision`, sinon `assignee` | ✓ | | |
| Dossier traité par | `agentTechnique`, sinon `traitedBy`, sinon `assignee` | | ✓ | |
| Conclusion (ajoutée au JSON par le front) | `conclusion`, sinon `rapportTechnique.conclusion` | | ✓ (sinon « Conclusion non renseignée ») | |
| Numéro et date de l'autorisation | `attestations[0].reference`, `attestations[0].sysdateCreated` | | | ✓ |
| Description des sites | `sites[].description` | | ✓ | |
| Signatures (image base64) | `signatureAgentTechnique`, `signatureDirecteurDrrrs`, `signatureSecretaireExecutif`, `signaturePresidence` (sinon `signatureDirecteurCommerce`) | | agent technique, Directeur DRRRS | Secrétaire Exécutif, président |

La fiche de facturation lit en plus, ajoutés au JSON par le front :

| Donnée | Chemin JSON | Défaut |
|---|---|---|
| Lignes facturées | `lignesFacturation[]` : `designation`, `codeNature`, `quantite`, `prixUnitaire`, `montant` | une ligne « Frais de dossier — nature du réseau » au montant de `fraisDossier` (`codeNatureFraisDossier` pour son code) |
| Montant en toutes lettres | `montantEnLettres` | ligne omise |
| Agent qui établit la fiche | `agentComptable`, sinon `approvedBy` | « le service Comptabilité » |
| Signatures | `signatureAgentComptable` (sinon `signatureAgentTechnique`, nom ASI), `signatureDirecteurDrrrs` | cadre vide |

Le total est la somme des montants (`quantite × prixUnitaire` quand `montant` manque). Sans ligne ni
`fraisDossier`, la fiche l'indique et le total s'imprime « — ». Paramètre facultatif `DATE_EMISSION`
(date imprimée, par défaut la date de génération).

`assignee` n'est pas une personne : c'est le libellé de l'étape (`flowable:assignee`, par
exemple « Service Numérotation »). Les modèles le gardent seulement en dernier recours.

- `agentDecision` : le nom affiché de l'agent qui prend la décision en cours. drrrs-back le pose
  sur `data` juste avant de faire avancer le circuit (`DemandeReseauService.submit` et
  `initAndSubmit`). À l'« Accepter » de la Numérotation, c'est donc l'agent qui émet la décharge.
  Le nom vient de `CurrentUser.nomPourCommentaire()` : nom affiché du profil kernel, sinon nom
  de l'employé, sinon nom du jeton Keycloak (`name`, ou prénom et nom), sinon le login. Le
  kernel met le login dans `displayName` quand le profil n'a pas de nom : un nom égal au login
  est donc ignoré.
- `codeNatureFraisDossier` : le code comptable des frais de dossier (« 24 » sur ARCEP-DEV).
  drrrs-back le lit dans le référentiel (paramètre `CODE_COMPTABLE` / `FRAIS_DOSSIER`, écran
  Codes comptables) et le pose sur `data` au « Pour Validation » de l'Ordre de Recette, juste
  avant l'événement `FicheFacturationReseau`. Si le référentiel ne répond pas, la décision passe
  et la fiche imprime « — ».
- `traitedBy` : le login de l'agent technique affecté par le Directeur DRRRS (`updateStep`).
- `agentTechnique` : facultatif. C'est le nom que le front peut ajouter au JSON en générant le
  rapport, pour imprimer un nom plutôt qu'un login.

Le DTO `DemandeReseauOutputDTO` porte un `serialVersionUID` figé : Flowable le stocke sérialisé
dans `data`, et un champ ajouté sans cette précaution rendrait illisibles les dossiers en cours.

Les signatures suivent la convention ASI : le front les ajoute au JSON (voir
`genererModeleAttestation` en ASI). Le préfixe `data:image/...;base64,` est accepté.

Les dates au format Gson (`2026-09-28T13:19:05.48+02:00[Europe/Paris]`) comme au format
Jackson (`…Z`) sont imprimées à l'heure de Libreville.

Paramètres facultatifs, en plus des trois images :

| Paramètre | Modèles | Rôle | Défaut |
|---|---|---|---|
| `FUSEAU_HORAIRE` | tous | fuseau d'impression | `Africa/Libreville` |
| `DATE_TRAITEMENT` | rapport | date de traitement imprimée | date de génération |
| `DATE_SIGNATURE` | attestation | date après « Le : » | date de création de l'attestation, sinon date de génération |
| `LIBELLES` | tous | libellés des énumérations | ceux de `reseau-vocabulaire.ts` |

## Ce qui a été vérifié

Les modèles ont été compilés et remplis avec les bibliothèques de Jaspersoft Studio 6.21.2, sur
les cinq exemples de `exemples/` :

| Exemple | Contenu |
|---|---|
| 1 | dossier 29 de la recette |
| 2 | réseau complet : 3 sites, 3 liaisons, renouvellement, pièces manquantes |
| 3 | signature du Président, et réseau ouvert au public |
| 4 | dossier presque vide |
| 5 | exemple 2 avec toutes les signatures et une conclusion |
| 7 | dossier 30 de la recette, avec `agentDecision` et `traitedBy` |
| 8 | dossier 30 avec les lignes de facturation, le montant en lettres et l'agent comptable (fiche de facturation) |

Chaque exemple a été rempli de trois façons :

- avec la source JSON passée au rapport ;
- en laissant la requête du modèle lire le flux JSON ;
- sans la police DejaVu.

Un dossier courant (un site) tient sur une page. Un grand réseau déborde sur une deuxième page,
mais aucun bloc ne s'y retrouve isolé :

- **Attestation** : le texte, les signatures et le QR code restent en page 1 ; seule l'annexe
  (sites, liaisons) passe en page 2.
- **Décharge** : la section 5 passe entière, avec le QR code.
- **Rapport** : les visas restent avec la conclusion.

Une revue indépendante (30/09/2026) a éprouvé les modèles sur 40 entrées limites : valeurs nulles
ou absentes, caractères spéciaux, nombres en texte ou en décimal, dates dans d'autres formats,
identifiants inconnus, signatures invalides. Les défauts relevés ont été corrigés. Une date
illisible s'imprime « — » au lieu de faire échouer le rapport, et un « null » n'est plus imprimé.

Le moteur du kernel doit :

- être en JasperReports 6.4 ou plus (expressions Java 8 avec lambdas, comme l'ASI) ;
- avoir Batik et zxing pour le QR code, comme pour les modèles ASI.

Pour ouvrir un modèle dans Studio : ajouter un adaptateur « JSON File » sur un fichier de
`exemples/` et laisser la requête vide. Les images ne s'affichent pas en aperçu tant qu'elles ne
sont pas fournies en paramètres.

## Choix à faire valider par le métier

1. **Numéro de l'autorisation.** La référence de la séquence kernel, `0084-28-09-2026`, est
   imprimée au format de l'acte officiel : `N° : 0084/AUT/RP/ARCEP/2026`.
2. **Signataires de l'attestation.** Deux blocs, sur le modèle de l'ASI :
   - « VISA DU SECRÉTAIRE EXÉCUTIF », avec `signatureSecretaireExecutif` (décision du 04/11/2026 : le Chef Centre n'existe plus dans les circuits) ;
   - « LE PRÉSIDENT DU CONSEIL DE RÉGULATION », avec `signaturePresidence`, ou à défaut
     `signatureDirecteurCommerce` : dans `processReseau`, la tâche « Signature du Président »
     est portée par le groupe DirectionCommerce.

   Le QR code se place entre les deux, comme sur l'attestation ASI.
3. **Rapport technique.** drrrs-back n'a pas d'entité `RapportTechnique` pour le réseau (voir
   `domain/drrrs/RapportTechnique.java` : « l'implantation et le reseau n'ont pas de rapport
   technique »). Le modèle décrit le réseau déclaré, sites avec leur description. Il imprime
   la conclusion si le front l'ajoute au JSON ; sinon, « Conclusion non renseignée ».
4. **Service émetteur.** Le rapport, la fiche de facturation et l'ordre de recette portent « VISA DU
   DIRECTEUR DRRRS » (décision du 04/11/2026), avec `signatureDirecteurDrrrs`. Le visa s'imprime
   quand le Directeur décide (décision du 08/11/2026), dans les 12 circuits :
   - à « Valider » de la Validation du traitement (`Flow_traitement_valider`), le circuit refait
     `RapportTechnique<Type>` et `FicheFacturation<Type>` : les versions produites à la sortie de
     l'Étude restent sans visa, le front relit la plus récente ;
   - à « Demander le Paiement » (`Flow_ordre_demander`), l'ordre de recette porte le visa dès sa
     production ;
   - le front joint à ces deux décisions la signature du groupe `DirectionDRRRS`
     (`DocumentsReseauService.visaDuDirecteur`) ; le service ne la reprend dans `data` qu'aux
     tâches `Task_validation_traitement` et `Task_ordre_recette`. Sans signature au service
     homologation, la décision part sans elle et le cadre reste vide.
5. **Adresse.** Le pied de page porte l'adresse actuelle (1030 avenue Paul Moukambi, Kalikak).
   Celle des modèles ASI (Haut de Gué-Gué, +241 01 44 88 11/12) est périmée.
6. **Réseau ouvert au public.** L'attestation est rédigée pour un réseau privé ; un dossier
   `OUVERT_AU_PUBLIC` affiche un bandeau rouge « Modèle réservé aux réseaux privés ».

## Reste à brancher (hors de ces fichiers)

Le fichier local `processReseau.bpmn20.xml` est aligné sur la v22 de l'administrateur,
redéployée en v24.

- **Décharge, à la Numérotation, comme l'ASI :**
  - fait (v25 du 30/09/2026) : `Flow_accepter` (« Accepter ») appelle
    `${createEvent._execute(execution,'DechargeReseau')}`, comme l'ASI appelle `Decharge` ;
  - fait (30/09/2026) : l'événement `DechargeReseau` est déclaré au kernel ARCEP-DEV (id 52), sur
    le modèle de l'événement ASI `Decharge` (id 43) :
    - alias et nom : `DechargeReseau` ;
    - classe : `DemandeReseau` (`picosoft.biz.arcep.domain.reseau.DemandeReseau`) ;
    - modèle de rapport : `DechargeReseau` (id 33), valable depuis le 30/09/2026 ;
    - ni courriel ni notification, comme l'ASI.

    Sur un kernel où il n'existe pas, l'appel est seulement journalisé et le circuit continue ;
  - optionnellement, déclarer `sendDechargeReseau` pour l'envoi par courriel, comme
    `sendDechargeAsi` ;
  - fait : le bouton « Visualiser décharge » du front lit `jrxml-events`.
- **Rapport technique et fiche de facturation : documents d'événement (01/10/2026)**, comme la
  décharge. Ce ne sont pas des pièces jointes :
  - `Flow_pour_validation` (Étude Technique → Validation Rapport) appelle
    `${createEvent._execute(execution,'RapportTechniqueReseau')}` ;
  - `Flow_ordre_validation` (Ordre de Recette → Validation Ordre) appelle
    `${createEvent._execute(execution,'FicheFacturationReseau')}` ;
  - `data` porte la conclusion, saisie par le technicien et enregistrée sur le dossier
    (`DemandeReseau.conclusion`), et le nom de l'agent qui décide (`agentDecision`, imprimé
    « Dossier traité par » / « Établie par ») ;
  - fait (01/10/2026) : les événements sont déclarés au kernel ARCEP-DEV comme `DechargeReseau`,
    par copie de celui-ci dans `kernel.k_e_pb_event_types`, liés à leur modèle par
    `kernel.k_e_pj_et_rt` : `RapportTechniqueReseau` (id 60, modèle 34) et `FicheFacturationReseau`
    (id 61, modèle 36), classe `DemandeReseau` (45), ni courriel ni notification. Une première
    déclaration les avait notés sous les id 53 et 54 : à vérifier dans `k_e_pb_event_types` ;
  - l'écran du dossier relit le PDF dans `jrxml-events` (bouton « Visualiser »), comme la
    décharge. Produits par le kernel, ils n'ont pas de montant en lettres. Depuis le 08/11/2026,
    ils sont refaits à « Valider » du Directeur avec son visa (voir le point 4 des choix à faire
    valider).
- **Autorisation**, comme `genererModeleAttestation` en ASI : générée par le signataire
  (Signature du Président ou du Dossier) avec `AttestationReseau`, signatures Presidence (à
  défaut DirectionCommerce) et Secrétaire Exécutif (rôle `can_generate_signed_attestation`), déposée
  avec `CreateAttachement` sur `attestations[0]`.

## Notifications du circuit (01/10/2026, processReseau v27)

Comme l'ASI, chaque étape avertit son groupe à l'entrée (`createEvent._execute` en
`event="start"`). Chaque événement est déclaré au kernel ARCEP-DEV sur la classe `DemandeReseau`,
avec un modèle de notification dont le destinataire (« Envoyer à ») est le **nom du groupe
Keycloak** de l'étape : le kernel envoie alors une notification à chaque membre du groupe.

En ASI, ce nom arrive par `${(assignee)!}`, car `data.assignee` y vaut le groupe à l'entrée de la
tâche. En Réseau, `assignee` est le libellé de l'étape (« Service Numérotation »), vide à la
saisie : avec `${(assignee)!}`, aucune notification n'atteignait personne (test du dossier
0037-01-10-2026). Le groupe est donc écrit dans le modèle, et la correction vaut pour toutes les
versions du circuit.

| Étape | Événement (id) | Modèle de notification (id) | Envoyer à | Objet |
|---|---|---|---|---|
| Saisie & Étude Complétude | `DepotReseauNotif` (63) | `DepotDossierReseau` (25) | `Reception` | Vous avez un nouveau dossier à traiter |
| Contrôle & Numérotation | `NumeriserReseauNotif` (51) | `NumerotationDossierReseau` (24) | `Numerotation` | Vous avez un nouveau dossier à numériser |
| Orientation | `OrientationDossierNotif` (64) | `OrientationDossierReseau` (26) | `ChefCentre` | Vous avez un nouveau dossier à orienter |
| Étude Technique | `EducationDossierNotif` (65) | `EtudeDossierReseau` (27) | `ServiceTechnique` | Vous avez un nouveau dossier à étudier |
| Validation Rapport, Validation Ordre | `ValidationDossierNotif` (66) | `ValidationDossierReseau` (28) | `ChefCentre` | Vous avez un nouveau dossier à valider |
| Établir l'Ordre de Recette | `ComptabilisationDossierNotif` (67) | `ComptabilisationDossierReseau` (29) | `Comptabilite` | Vous avez un nouveau dossier à comptabiliser |
| Signature du Président | `SignaturePresidenceNotif` (68) | `SignaturePresidenceReseau` (31) | `DirectionCommerce` | Vous avez un nouveau dossier à signer |
| Signature du Dossier | `SignatureDossierNotif` (69) | `SignatureDossierReseau` (30) | `ChefCentre` | Vous avez un nouveau dossier à signer |
| Affectation (front, Directeur DRRRS) | `AssignementEmployeeNotif` (62) | `AssignementEmployee` (17, partagé avec l'ASI) | `${(assignee)!}` | Vous avez été assigné au nouveau dossier |

Les dossiers déjà engagés gardent la version du circuit sous laquelle ils ont démarré : seuls
ceux de la v27 et après déclenchent les notifications d'Orientation, d'Étude, de Validation et de
Comptabilisation.

## Notifications au demandeur en ligne (09/11/2026, les 12 circuits)

Le rapport d'étude ARCEP le demande pour la DRRRS : « Ajouter un système de notification
automatique pour assurer la communication avec les usagers ». Trois événements avertissent le
demandeur d'un dossier déposé en ligne (`data.web`) ; un dossier déposé au guichet n'en déclenche
aucun, son demandeur n'ayant pas de compte.

| Moment | Où dans le circuit | Événement | Envoyer à | Objet proposé |
|---|---|---|---|---|
| Dossier retourné pour correction | « Retourner » de la Saisie (`Flow_saisie_retour`) | `RetourDemandeurNotif` | `${(demandeurEnLigne)!}` | Votre dossier vous est retourné pour correction |
| Paiement demandé | « Demander le Paiement » (`Flow_ordre_demander`) | `PaiementDemandeurNotif` | `${(demandeurEnLigne)!}` | Votre dossier attend le paiement des frais |
| Dossier clôturé | fin du circuit (« Clôturé ») | `ClotureDemandeurNotif` | `${(demandeurEnLigne)!}` | Votre dossier est clôturé |

`demandeurEnLigne` est le SID du demandeur (la variable `initiator` du circuit), celui que le kernel
connaît pour ses droits ACL ; le service le pose dans `data` avant chaque décision. Si le modèle de
notification attend un autre identifiant, l'adapter à la déclaration. Chaque événement se déclare
sur chacune des 12 classes, comme les notifications des étapes ; tant qu'il ne l'est pas,
`createEvent._execute` le journalise et le circuit continue.

## Modèles USSD (Numérotation, 06/10/2026)

Le dossier USSD (`DemandeUssd`, circuit `processUssd`, classe kernel 46) est refait sur le Réseau.
Ses quatre modèles reprennent la mise en page des modèles Réseau. Les rubriques propres au réseau
(nature du réseau, types, services, sites, liaisons) y sont remplacées par celles du formulaire
officiel USSD : nature de l'activité (3), renseignements techniques (4), codes sollicités par
préférence (5), description des services (6) et tarif aux usagers (7).

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeUssd.jrxml` | `DechargeUssd` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueUssd.jrxml` | `RapportTechniqueUssd` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationUssd.jrxml` | `FicheFacturationUssd` | l'**événement** du même nom, sur « Pour Validation » d'Établir l'Ordre de Recette |
| `AttestationUssd.jrxml` | `AttestationUssd` | l'écran du dossier (`detail-ussd`), aux signatures, comme `AttestationReseau` |

La déclaration au kernel se fait comme pour le Réseau : PDF, mêmes trois ressources
(`arcepLogo`, `RGUTJ`, `logo-arcep-1`). Les trois événements existent déjà sur la classe
`DemandeUssd`, mais ne sont pas encore reliés à leur modèle.

Données propres à l'USSD (racine : `DemandeUssdOutputDTO`) :

- `natureActivite` et `natureActivitePrecision` (« Autre : … ») ; `codesAttribues`, `codesEnUtilisation` et
  `tauxUtilisation` décrivent ce que l'opérateur détient **déjà** (imprimés « Codes USSD déjà attribués ») ;
  `nombreCodesSollicites`, `formatCodes`, `descriptionServices` et `tarifUsagers` ;
- `codes[]` (`format`, `code`, `rang`, `codeAttribue`) : triés par rang, une ligne sans code est ignorée,
  un rang illisible passe en fin de liste ;
- `attributions[]` (`format`, `code`, `rang`) : le tableau « Codes USSD à attribuer » que le technicien
  remplit à l'Étude (depuis le 21/10/2026). Le **rapport** l'imprime en rubrique 3, la **décision** en
  rubrique 3 « Codes USSD attribués ». Un dossier antérieur, qui n'a que `codes[].codeAttribue`, est lu
  dans ce champ. Sans aucun code, le rapport dit « Aucun code à attribuer n’est saisi » ; la décision
  affiche « Aucun code attribué » et un bandeau rouge « décision à ne pas signer en l'état » ;
- `codesAttribues`, `codesEnUtilisation` et `tauxUtilisation` sont désormais calculés par le serveur à
  partir de `codesDejaAttribues[]` (`code`, `enUtilisation`) ; les modèles impriment les compteurs ;
- la **décharge** abrège les services et le tarif (environ deux lignes, « … (texte intégral au
  dossier) ») pour tenir sur une page ; le rapport et la décision les impriment en entier ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de codes USSD », le même
  libellé que l'écran ;
- numéro de la décision : `attestations[0].reference` imprimé « 0031/ATT/USSD/ARCEP/2026 ».

**À faire valider par le métier** : le titre « DÉCISION D’ATTRIBUTION DE CODES USSD » (l'écran parle
d'autorisation), le format du numéro, le texte juridique et la durée de validité (paramètre
`DUREE_VALIDITE`, par défaut « Cinq (05) ans renouvelable »).

Vérifié avec JasperReports 6.21.2 sur cinq exemples (`exemples/ussd/`), en trois modes : source
JSON passée au rapport, requête du modèle, et sans les polices DejaVu. Aucun échec, aucun « null »
imprimé. Un dossier courant tient sur une page pour chacun des quatre modèles. Quand un dossier
long déborde, la conclusion reste avec les visas, et le texte juridique avec les signatures.
Le 21/10/2026, le rapport et la décision (codes à attribuer) ont été revérifiés sur sept exemples :
`6-ussd-attributions` (tableau des codes à attribuer, formats par code) et `7-ussd-sans-attribution`
(tableau vide) s'ajoutent ; `2-ussd-attribue-signe` vérifie la lecture de l'ancien `codeAttribue`. La
décharge et la fiche régénérées sont identiques octet pour octet. Le kernel ne permettant pas de
modifier un modèle, les deux modèles changés y sont déclarés sous de nouveaux noms :
`RapportTechniqueUssdAttribution` (relié à l'événement `RapportTechniqueUssd`) et
`AttestationUssdAttribution` (nom employé par l'écran du dossier).

Les modèles sont **générés** par `outils/gen_ussd.py` à partir des modèles Réseau de ce dossier.
Après une modification d'un modèle Réseau à reporter, relancer `python outils/gen_ussd.py`, qui
réécrit les quatre fichiers `*Ussd.jrxml`, puis refaire les rendus d'essai.

## Modèles MMSI (Numérotation, 08/10/2026)

Le dossier MMSI (`DemandeMmsi`, circuit `processMmsi`, classe kernel 47) est refait sur l'USSD,
donc sur le Réseau. Ses quatre modèles, `DechargeMmsi`, `RapportTechniqueMmsi`,
`FicheFacturationMmsi` et `AttestationMmsi`, se déclarent et se produisent comme ceux de l'USSD
(tableau ci-dessus, au nom près ; la décision vient de l'écran `detail-mmsi`).

Données propres au MMSI (racine : `DemandeMmsiOutputDTO`) :

- la rubrique 3 du formulaire officiel : `categorie` (station de navire, côtière, d'aéronef, aide à la
  navigation) et les cases cochées `besoins[]`, imprimées dans l'ordre du formulaire, sans doublon. Le
  libellé de la ligne suit la catégorie (« Besoins de communications et types d’appels » pour un navire,
  « Type(s) de station » pour une aide à la navigation…) ;
- le mobile : `nomMobile` et `immatriculationMobile`, sur une ligne pleine largeur ;
- le **MMSI attribué** : `mmsiAttribue`, saisi par le technicien à l'Étude, blancs retirés. Le rapport
  l'imprime ou « — » ; sans MMSI, la décision le signale et porte le bandeau rouge « décision à ne pas
  signer en l'état » ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de numéro MMSI » ;
- la décision s'intitule « DÉCISION D’ATTRIBUTION DE NUMÉRO MMSI », numéro `attestations[0].reference`
  imprimé « 0032/ATT/MMSI/ARCEP/2026 ».

**À faire valider par le métier** : le titre et le numéro ; le texte juridique proposé (loi
n°026/2018, plan national de numérotation, Recommandation UIT-R M.585 ; MMSI propre à la station,
changements à déclarer, retrait possible) ; la durée de validité (`DUREE_VALIDITE`, « Cinq (05) ans
renouvelable » repris de l'USSD, alors qu'un MMSI suit en principe la station) ; le libellé du nom et
de l'immatriculation du mobile, que le formulaire officiel ne nomme pas.

Vérifié sur sept exemples (`exemples/mmsi/`), dans les trois modes, sans échec ni « null » imprimé ;
un dossier courant et un dossier signé tiennent sur une page pour les quatre modèles. Générés par
`python outils/gen_mmsi.py`.

## Modèles PQ (Numérotation, 08/10/2026)

Le dossier PQ, bloc de numéros (`DemandePq`, circuit `processPq`, classe kernel 48), est refait sur
l'USSD. Ses quatre modèles, `DechargePq`, `RapportTechniquePq`, `FicheFacturationPq` et
`AttestationPq`, se déclarent et se produisent comme ceux de l'USSD (la décision vient de l'écran
`detail-pq`).

Données propres au PQ (racine : `DemandePqOutputDTO`) :

- `natureActivite`, `typeOperation` (attribution ou **restitution**), `etatUtilisationBlocs`,
  `referenceAutorisationAnterieure` ;
- `blocs[]` (`bloc`, `rang`, `blocAttribue`) : triés par rang, imprimés « BPQ sollicité(s) par
  préférence » ou « BPQ restitué(s) » ;
- `attributions[]` (`bloc`, `rang`) : le tableau « Blocs à attribuer » que le technicien remplit à
  l'Étude (depuis le 21/10/2026, comme les codes USSD). Le **rapport** l'imprime sous les blocs
  sollicités, la **décision** en rubrique 3 ; un dossier antérieur, qui n'a que `blocs[].blocAttribue`,
  est lu dans ce champ. Sans bloc attribué : « Aucun bloc attribué » et le bandeau rouge « décision à
  ne pas signer en l'état ». Une restitution n'a pas de blocs à attribuer ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de bloc de numéros (PQ) » ;
- la décision s'intitule « DÉCISION D’ATTRIBUTION DE BLOC DE NUMÉROS », numéro imprimé
  « 0042/ATT/PQ/ARCEP/2026 ».

**À faire valider par le métier** : le titre, le numéro, le texte juridique et la durée de validité,
comme pour l'USSD ; et surtout la **restitution**. `AttestationPq` est une décision d'attribution :
pour une restitution, elle s'imprime avec le bandeau « à ne pas signer ». Il faut décider quel acte
délivrer (un acte de restitution, ou aucun), si une restitution paie des frais de dossier et sous quel
libellé, et ce que désigne alors `referenceAutorisationAnterieure`. La nature de la demande (Nouvelle,
Modification, Renouvellement), absente du formulaire officiel PQ, est imprimée comme le DTO la porte.

Vérifié sur sept exemples (`exemples/pq/`, jusqu'à 24 blocs et 8 pièces), dans les trois modes, sans
échec ni « null » imprimé. Un dossier courant et un dossier signé tiennent sur une page ; dans les cas
extrêmes, les blocs de fin (section 5 et QR, conclusion et visas, texte juridique et signatures)
passent ensemble en page 2. Générés par `python outils/gen_pq.py`.
Le 21/10/2026, le rapport et la décision (blocs à attribuer) ont été revérifiés sur neuf exemples :
`8-pq-attributions` et `9-pq-sans-attribution` s'ajoutent, `2-pq-attribue-signe` vérifie la lecture de
l'ancien `blocAttribue`. La décharge et la fiche régénérées sont identiques octet pour octet. Comme pour
l'USSD, les deux modèles changés se déclarent au kernel sous de nouveaux noms :
`RapportTechniquePqAttribution` (relié à l'événement `RapportTechniquePq`) et `AttestationPqAttribution`
(nom employé par l'écran du dossier).

## Modèles Numéro Court (Numérotation, 09/10/2026)

Le dossier Numéro Court (`DemandeNumeroCourt`, circuit `processNumeroCourt`, classe kernel 49) est
refait sur l'USSD. Ses quatre modèles, `DechargeNumeroCourt`, `RapportTechniqueNumeroCourt`,
`FicheFacturationNumeroCourt` et `AttestationNumeroCourt`, se déclarent et se produisent comme ceux
de l'USSD (la décision vient de l'écran `detail-numerocourt`).

Données propres au Numéro Court (racine : `DemandeNumeroCourtOutputDTO`) :

- rubrique 3 du formulaire officiel : `natureActivite` (et sa précision si « Autre »), `porteeReseau`,
  `periodeAttribution` (période souhaitée, en texte libre) ;
- rubrique 4, spécification de services : `typeNumero` (Classique ou Gold), `numeroSouhaite`,
  `numerosRattachement[]`, `typeExploitation`, `modeExploitation` (le type de facturation ne
  s'imprime que pour un numéro normal), le trafic (quatre cases et la précision) et le point focal ;
- `redevanceAnnuelle` (4 000 000 ou 10 000 000 FCFA selon le type), imprimée sur le rapport et la
  décision ;
- le **numéro attribué** vient seulement de `numeroAttribue`, saisi à l'Étude ; rien n'est déduit du
  numéro souhaité. Sans lui : « Aucun numéro court attribué » et le bandeau rouge « décision à ne pas
  signer en l'état » ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de numéro court » ;
- la décision s'intitule « DÉCISION D’ATTRIBUTION DE NUMÉRO COURT », numéro imprimé
  « 0047/ATT/NC/ARCEP/2026 ».

**À faire valider par le métier** : le titre, le numéro et le texte juridique proposé ; la durée de
validité (`DUREE_VALIDITE`, cinq ans par défaut), alors que le demandeur indique une période souhaitée
et que le dossier n'a pas de champ pour la période accordée ; la **redevance annuelle**, codée en dur
dans le back, imprimée mais facturée par aucun document du circuit (qui l'émet, et quand ?).

Vérifié sur six exemples (`exemples/numerocourt/`), dans les trois modes, sans échec ni « null »
imprimé ; un dossier courant, un renouvellement signé et un dossier en cours tiennent sur une page.
Générés par `python outils/gen_numerocourt.py`.

## Modèles Numéro Court Urgences (Numérotation, 14/10/2026)

Le dossier Numéro Court Urgences (`DemandeNumeroCourtUrgence`, circuit `processNumeroCourtUrgence`,
classe kernel 50) est refait sur l'USSD. Ses quatre modèles, `DechargeNumeroCourtUrgence`,
`RapportTechniqueNumeroCourtUrgence`, `FicheFacturationNumeroCourtUrgence` et
`AttestationNumeroCourtUrgence`, se déclarent et se produisent comme ceux de l'USSD (la décision
vient de l'écran `detail-numerocourturgence`).

Données propres (racine : `DemandeNumeroCourtUrgenceOutputDTO`) : nature de l'activité, portée,
période souhaitée, `descriptionService`, `numeroSouhaite`, `numerosRattachement[]`, type
d'exploitation, trafic et point focal. Ni type de numéro, ni redevance : les appels vers un numéro
d'urgence sont gratuits.

- Le **numéro attribué** vient seulement de `numeroAttribue`, saisi à l'Étude ; sans lui, « Aucun
  numéro court d’urgence attribué » et le bandeau rouge « décision à ne pas signer en l'état » ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de numéro court de service
  d’urgence » ;
- la décision s'intitule « DÉCISION D’ATTRIBUTION DE NUMÉRO COURT D’URGENCE », numéro imprimé
  « 0051/ATT/NCU/ARCEP/2026 ».

**À faire valider par le métier** : le titre, le numéro, le texte juridique proposé (numéro réservé
aux services d'urgence, gratuit pour les appelants, incessible) et la durée de validité. La décharge
d'un dossier courant tient sur une page avec une ligne de marge : à partir de quatre pièces ou de six
numéros de rattachement, la section 5 et le QR passent ensemble en page 2, comme pour l'USSD.

Vérifié sur sept exemples (`exemples/numerocourturgence/`), dans les trois modes, sans échec ni
« null » imprimé. Générés par `python outils/gen_numerocourturgence.py`.

## Modèles ISPC (Numérotation, 14/10/2026)

Le dossier ISPC, code de point sémaphore international (`DemandeIspc`, circuit `processIspc`, classe
kernel 51), est refait sur l'USSD. Ses quatre modèles, `DechargeIspc`, `RapportTechniqueIspc`,
`FicheFacturationIspc` et `AttestationIspc`, se déclarent et se produisent comme ceux de l'USSD (la
décision vient de l'écran `detail-ispc`).

Données propres (racine : `DemandeIspcOutputDTO`) :

- rubrique 6, `fonctions[]` (`fonction`, `precisionAutre`) : imprimées dans l'ordre du formulaire,
  sans doublon, sous leur libellé (« Relais SCCP », « SEP (SP sans fonction STP) »…) ;
- point sémaphore local : `fabricantTypeSemaphore`, `adressePhysiqueSemaphore`, `dateMiseEnService`
  (imprimée « décembre 2026 », ramenée au fuseau du Gabon), `lieuSemaphoreMpt` ; point distant :
  `semaphoreDistantNomAdresse`, `semaphoreDistantEmplacement`, `semaphoreDistantCodeIspc` ;
- le **code attribué** vient seulement de `codeIspcAttribue`, saisi à l'Étude ; sans lui, le bandeau
  rouge « décision à ne pas signer en l'état » ;
- la fiche a pour ligne par défaut « Frais de dossier — attribution de code ISPC » ;
- la décision s'intitule « DÉCISION D’ATTRIBUTION DE CODE ISPC », numéro
  « <n>/ATT/ISPC/ARCEP/<aaaa> ».

**À faire valider par le métier** : le titre, le numéro, le texte juridique proposé (loi
n°026/2018, plan national de numérotation, Recommandation UIT-T Q.708 ; code incessible, changements
à déclarer, retrait possible) et la durée de validité.

Vérifié sur sept exemples (`exemples/ispc/`), dans les trois modes, sans échec ni « null » imprimé ;
un dossier courant tient sur une page. Générés par `python outils/gen_ispc.py`.

## Fiches de facturation : forfait sans quantité, code nature DRRRS (16/10/2026)

Un frais de dossier est un forfait : les sept fiches (Réseau et les six types Numérotation) n'ont
plus de colonnes « Qté » ni « Prix unitaire » ; le détail se lit N° / Désignation / Code nature /
Montant. Les fiches Numérotation sont régénérées par leurs outils à partir de la fiche Réseau.

Le code nature n'est plus celui de l'ASI (`CODE_COMPTABLE` / `FRAIS_DOSSIER`) mais
`CODE_COMPTABLE` / `FRAIS_DOSSIER_DRRRS` (référentiel, id 15), commun à tous les types DRRRS. Sa
valeur est **provisoire (24)** : la remplacer au référentiel par le code comptable DRRRS.

Au kernel, la mise à jour d'un modèle existant échoue (erreur interne) et sa suppression est
refusée tant que des fiches produites en dépendent. Les nouvelles fiches sont donc déclarées sous de
nouveaux noms, et les événements `FicheFacturation<X>` reliés à elles ; les anciens modèles (36, 39,
43, 47, 51, 55, 59) restent au kernel, inutilisés.

| Événement | Nouveau modèle (id) |
|---|---|
| `FicheFacturationReseau` (61) | `FicheFacturationReseauForfait` (61) |
| `FicheFacturationUssd` (73) | `FicheFacturationUssdForfait` (62) |
| `FicheFacturationMmsi` (85) | `FicheFacturationMmsiForfait` (63) |
| `FicheFacturationPq` (97) | `FicheFacturationPqForfait` (64) |
| `FicheFacturationNumeroCourt` (109) | `FicheFacturationNumeroCourtForfait` (65) |
| `FicheFacturationNumeroCourtUrgence` (121) | `FicheFacturationNumCourtUrgenceForfait` (66, nom limité à 40 caractères) |
| `FicheFacturationIspc` (133) | `FicheFacturationIspcForfait` (67) |

Vérifiées avec JasperReports 6.21.2 sur les exemples de chaque type, en trois modes, sans échec.

## Ordre de recette commun, fiche à l'Étude technique (16/10/2026)

Aligné sur le `processAsi` déployé (v152) : à l'**Étude Technique**, `SectionFacture`,
`SectionRapportTechnique` et `AdjustFraisParticulier` sont en écriture — l'agent technique établit
le rapport **et la fiche de facturation** ; à **« Établir l'Ordre de Recette »**,
`SecrtionOrdreRecette` — la Comptabilité établit l'**ordre de recette** (modèle ASI
`OrdredeRecette`, id 11).

Dans les sept circuits DRRRS (Réseau et les six types Numérotation) :

| Événement | Transition | Modèle |
|---|---|---|
| `FicheFacturation<Type>` | « Pour Validation » de l'**Étude Technique** (avec `RapportTechnique<Type>`) | `FicheFacturation<Type>Forfait` |
| `OrdreRecette<Type>` (ids 142 à 148) | « Pour Validation » d'**Établir l'Ordre de Recette** | `OrdreRecetteDrrrs` (id 68), **commun** |

`OrdreRecetteDrrrs.jrxml` est généré par `outils/gen_ordre_recette.py` à partir de
`FicheFacturationReseau.jrxml` : même en-tête, mêmes cadres et même tableau ; titre « ORDRE DE
RECETTE », partie versante, objet (le type se lit dans `className`), détail des frais, « Arrêté le
présent ordre de recette à la somme de … » avec le montant **en lettres calculé par le modèle**
(règles traditionnelles ; « quatre millions de francs CFA »), note de paiement reprise de
l'ordre de recette d'ASI, « Établi par » l'agent comptable et visa du Directeur DRRRS.

Le back pose `codeNatureFraisDossier` sur `data` à l'Étude technique et à l'Ordre de recette
(`produitUnDocumentDeFacturation`). Vérifié avec JasperReports 6.21.2 sur un exemple par type et un
dossier minimal, en trois modes, sans échec ; montants éprouvés : 50 000, 71, 1 000, 80 000,
251 250, 500 000, 4 000 000.

Les dossiers déjà engagés gardent la version de circuit sous laquelle ils ont démarré : fiche à
l'Ordre de recette, sans ordre de recette.

**Version à douze types (22/10/2026).** Le modèle commun nommait la demande d'après `className`
pour les sept premiers types et retombait sur le libellé du Réseau pour tout autre : un dossier
d'implantation s'y lisait « réseau ». `OrdreRecetteDrrrs.jrxml` connaît désormais les cinq types
refaits sur le Réseau (Implantation, Installateur, Aéronef, Navire, Déclaratif : intitulés des
formulaires officiels, désignation de repli des frais) et lit la nature de l'implantation sur la
station. Le kernel ne sachant pas mettre à jour un modèle, cette version y est déclarée sous le nom
**`OrdreRecetteDrrrsTousTypes`**, reliée aux événements `OrdreRecette<Type>` des cinq nouveaux
types ; l'ancien `OrdreRecetteDrrrs` (id 68) reste relié aux sept premiers, pour lesquels les deux
versions impriment le même texte (vérifié sur les huit exemples du banc, dans les trois modes).

## Modèles Implantation (Réseaux & Infrastructures, 21/10/2026)

Le dossier d'implantation de station radioélectrique (`DemandeImplantation`, circuit
`processImplantation`) est refait sur le Réseau, comme les six types de la Numérotation : mêmes
étapes, dépôt web, signature du Président du Conseil de Régulation, fiche de facturation à l'Étude
technique et ordre de recette commun. Ses quatre modèles reprennent la mise en page des modèles
Réseau.

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeImplantation.jrxml` | `DechargeImplantation` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueImplantation.jrxml` | `RapportTechniqueImplantation` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationImplantation.jrxml` | `FicheFacturationImplantation` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `AttestationImplantation.jrxml` | `AttestationImplantation` | l'écran du dossier (`detail-implantation-station`), aux signatures |

L'ordre de recette est l'événement `OrdreRecetteImplantation`, relié au modèle commun dans sa
version à douze types, `OrdreRecetteDrrrsTousTypes` (voir plus haut). Les modèles se déclarent au
kernel comme ceux du Réseau : PDF, mêmes trois ressources (`arcepLogo`, `RGUTJ`, `logo-arcep-1`),
événements sur la classe `DemandeImplantation`. Type neuf, la fiche n'a pas d'ancien modèle : un
seul nom, sans « Forfait ».

**Frais : les deux postes de l'annexe 1 du formulaire** (décision du 22/10/2026). Frais d'étude
de dossier, 100 000 FCFA « payable pour chaque site lors du dépôt », et redevance d'implantation,
500 000 FCFA « payable une seule fois lors de la délivrance de l'autorisation » : arrêtés au dépôt
d'après le référentiel (`FRAIS_DOSSIER_DRRRS` / `IMPLANTATION` et `REDEVANCE_DRRRS` /
`IMPLANTATION`, à créer avec ces montants), facturés ensemble sur la fiche et sur l'ordre de recette
(600 000 FCFA). Le back pose les deux lignes (`lignesFacturation[]`, codes comptables
`FRAIS_DOSSIER_DRRRS` et `REDEVANCE_IMPLANTATION` de `CODE_COMPTABLE`) sur `data` à l'Étude et à
l'Ordre de recette ; sans elles, la fiche compose les mêmes deux lignes. Les frais de contrôle
annuels de l'annexe (par station et par service) restent hors du dossier.

Données propres à l'implantation (racine : `DemandeImplantationOutputDTO`) :

- la station, dans `station` : `natureImplantation`, `typeStation`, `typeTrafic` et `natureTrafic`
  (« Voix, trafic national »), le support (`natureSupport`, `hauteurSupport`, `hauteurTotale`),
  l'antenne (`typeAntenne`, `positionnement`) et l'installateur (`installateurRaisonSociale`,
  `installateurIdentite`) ;
- le site, dans `station.siteImplantation` : imprimé dans le **tableau des sites du Réseau** (sous-jeu
  `dsSites`), sur une ligne recomposée champ par champ — la source JSON de Jasper lit un objet comme un
  texte vide —, `villeQuartier` tenant la colonne Ville. Le rapport y ajoute les contraintes du site
  (établissements sensibles, zones réglementées, pylône à moins de 500 m) ;
- les fréquences, `station.frequences[]` (`sens`, `frequenceCentraleMhz`, `bandeMhz`, `zoneServiceKm`,
  `parWatts`) : un tableau au rapport et à l'autorisation, leur nombre à la décharge ;
- la décharge imprime les deux postes de l'annexe 1 (la redevance « due à la délivrance de
  l'autorisation ») ; la fiche, ses deux lignes ;
- l'autorisation s'intitule « AUTORISATION D’IMPLANTATION DE STATION RADIOÉLECTRIQUE » ; elle est
  rangée sur la station du dossier, d'où son numéro `station.attestations[0].reference`, imprimé
  « 0045/AUT/IMPL/ARCEP/2026 ». Quand la conclusion de l'étude commence par « Avis défavorable », un
  bandeau rouge la signale comme à ne pas signer en l'état.

**À faire valider par le métier** : le titre, le format du numéro (`AUT/IMPL`), le texte juridique
proposé (loi n°026/2018 ; station, site et fréquences désignés ; modification soumise à nouvelle
demande ; exposition du public ; incessible ; retrait possible) et la durée de validité
(`DUREE_VALIDITE`, « Cinq (05) ans renouvelable »).

Vérifié avec JasperReports 6.21.2 sur six exemples (`exemples/implantation/`), dans les trois modes,
sans échec ni « null » imprimé : un dossier courant et un dossier signé tiennent sur une page pour les
quatre modèles, la fiche et l'ordre de recette du dossier signé totalisant 600 000 FCFA (« six cent
mille francs CFA ») ; avec douze fréquences, la conclusion reste avec les visas et le texte juridique avec
les signatures ; un dossier sans station imprime « — » partout. Générés par
`python outils/gen_implantation.py`.

## Modèles Installateur (Réseaux & Infrastructures, 22/10/2026)

Le dossier d'installateur, distributeur ou sous-distributeur d'équipements de communications
électroniques (`DemandeInstallateur`, circuit `processInstallateur`) est refait sur le Réseau, comme
l'implantation : mêmes étapes, dépôt web, signature du Président du Conseil de Régulation, fiche de
facturation à l'Étude technique et ordre de recette commun. Ses quatre modèles reprennent la mise
en page des modèles Réseau.

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeInstallateur.jrxml` | `DechargeInstallateur` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueInstallateur.jrxml` | `RapportTechniqueInstallateur` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationInstallateur.jrxml` | `FicheFacturationInstallateur` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `AttestationInstallateur.jrxml` | `AttestationInstallateur` | l'écran du dossier (`detail-installateur`), aux signatures |

L'ordre de recette est l'événement `OrdreRecetteInstallateur`, relié au modèle commun
`OrdreRecetteDrrrsTousTypes`, qui imprime déjà l'intitulé du formulaire et la nature de la demande
de ce type (vérifié sur les six exemples). Les modèles se déclarent au kernel comme ceux du
Réseau : PDF, mêmes trois ressources (`arcepLogo`, `RGUTJ`, `logo-arcep-1`), événements sur la
classe `DemandeInstallateur`.

**Frais : la rubrique 11 du formulaire** (décisions du 22/10/2026). Frais de dossier « payables
lors du dépôt » : 100 000 FCFA pour un installateur et/ou distributeur, 50 000 pour un
sous-distributeur seul. Redevance annuelle « communiquée par l'ARCEP après validation du dossier » :
2 000 000 (installateur), 1 000 000 (distributeur), 150 000 (sous-distributeur), **additionnées** en
cas de cumul, la première annuité facturée avec les frais sur la fiche et l'ordre de recette ; un
renouvellement paie les mêmes montants. Les montants viennent du référentiel, à créer :
`FRAIS_DOSSIER_DRRRS` / `INSTALLATEUR_DISTRIBUTEUR` et `SOUS_DISTRIBUTEUR`, `REDEVANCE_DRRRS` /
`INSTALLATEUR`, `DISTRIBUTEUR` et `SOUS_DISTRIBUTEUR` ; codes comptables `FRAIS_DOSSIER_DRRRS` et
`REDEVANCE_INSTALLATEUR` de `CODE_COMPTABLE`. Le back les arrête sur le dossier d'après les qualités
(une redevance par qualité, et leur somme) et pose `lignesFacturation[]` sur `data` à l'Étude et à
l'Ordre de recette ; sans elles, la fiche compose les mêmes lignes.

Données propres à l'installateur (racine : `DemandeInstallateurOutputDTO`) :

- la demande : `natureDemande` (et `referenceAutorisationAnterieure` d'un renouvellement), les
  qualités `qualites[].qualite`, l'étendue `etendues[]` (« Autre » avec `etendueAutrePrecision`), la
  zone (`zoneLibreville`, `autresLocalites`) ;
- les moyens, au rapport : accueil (`permanenceAccueil`, `repondeurEnregistreur`), `surfaceLocaux`,
  `vehicules`, l'outillage `outillages[]` (un « autre matériel » s'imprime par sa désignation),
  `agences`, `activitesAnterieures`, et les techniciens `techniciens[]` en tableau (même composant
  que les sites du Réseau) ;
- la décharge imprime le nombre de techniciens et non leur tableau, qui ferait passer la
  confirmation de réception en page 2 ; la ligne « Nature d'activité » du Réseau y porte la forme
  juridique et le NIF ;
- l'autorisation nomme les qualités dans son titre (« AUTORISATION D’INSTALLATEUR ET DE
  DISTRIBUTEUR ») ; elle est rangée sur le dossier, d'où son numéro `attestations[0].reference`,
  imprimé « 0052/AUT/INST/ARCEP/2026 ». Quand la conclusion de l'étude commence par « Avis
  défavorable », un bandeau rouge la signale comme à ne pas signer en l'état.

**À faire valider par le métier** : le titre, le format du numéro (`AUT/INST`), le texte juridique
proposé (loi n°026/2018 ; activité limitée aux qualités et à la zone désignées ; moyens déclarés ;
redevance annuelle ; incessible ; retrait possible) et la durée de validité (`DUREE_VALIDITE`,
« Cinq (05) ans renouvelable », reprise du Réseau faute de mention au formulaire).

Vérifié avec JasperReports 6.21.2 sur six exemples (`exemples/installateur/`), dans les trois modes,
sans échec ni « null » imprimé : chaque décharge tient sur une page ; la fiche et l'ordre de recette du
dossier signé totalisent 3 100 000 FCFA (« trois millions cent mille francs CFA ») ; avec douze
techniciens et trois qualités, le rapport passe sur deux pages et le titre de l'autorisation sur trois
lignes ; un dossier sans qualité imprime « — » partout. Générés par `python outils/gen_installateur.py`.

## Modèles Aéronef (Fréquences, 22/10/2026)

Le dossier de station radioélectrique à bord d'un aéronef (`DemandeAeronef`, circuit
`processAeronef`) est refait sur le Réseau, comme l'implantation et les installateurs : mêmes
étapes, dépôt web, signature du Président du Conseil de Régulation, fiche de facturation à l'Étude
technique et ordre de recette commun. Ses quatre modèles reprennent la mise en page des modèles
Réseau.

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeAeronef.jrxml` | `DechargeAeronef` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueAeronef.jrxml` | `RapportTechniqueAeronef` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationAeronef.jrxml` | `FicheFacturationAeronef` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `AttestationAeronef.jrxml` | `AttestationAeronef` | l'écran du dossier (`detail-aeronef`), aux signatures |

L'ordre de recette est l'événement `OrdreRecetteAeronef`, relié au modèle commun
`OrdreRecetteDrrrsTousTypes`, qui imprime déjà l'intitulé du formulaire et la désignation des frais
de ce type (vérifié sur les six exemples). Les modèles se déclarent au kernel comme ceux du Réseau :
PDF, mêmes trois ressources (`arcepLogo`, `RGUTJ`, `logo-arcep-1`), événements sur la classe
`DemandeAeronef`.

**Frais : la rubrique 9 du formulaire.** Frais de dossier de 200 000 FCFA « par aéronef », sans
redevance : un forfait, arrêté au dépôt d'après le référentiel (`FRAIS_DOSSIER_DRRRS` / `AERONEF`, à
créer avec ce montant), ajustable à l'Étude technique avec un motif (`commentaireFrais`). Le back pose
`codeNatureFraisDossier` (code comptable `FRAIS_DOSSIER_DRRRS`) sur `data` à l'Étude et à l'Ordre de
recette ; la fiche compose sa ligne unique, « Frais de dossier — station radioélectrique à bord d’un
aéronef », celle de l'ordre de recette commun.

Données propres à l'aéronef (racine : `DemandeAeronefOutputDTO`) :

- la demande : `natureDemande` (et `referenceAutorisationAnterieure` d'un renouvellement),
  l'appareil `immatriculationAeronef`, la situation antérieure `possedaitAeronefRadio` (au rapport),
  la restriction de parcours `restrictionParcours` (IFR ou FR), le trafic à écouler (`traficVoix`,
  `traficDonnees`, `traficAutres` et `traficAutresPrecision`, `traficNational`,
  `traficInternational` : « Voix, Données — trafic national et international ») ;
- les équipements de bord `equipements[]` (`designation`, `marque`, `typeMateriel`, `puissance`,
  `bandesFrequences`) : un tableau au rapport et à l'autorisation (même composant que les sites du
  Réseau), leur nombre à la décharge ;
- l'autorisation s'intitule « AUTORISATION D’EXPLOITATION DE STATION RADIOÉLECTRIQUE À BORD D’UN
  AÉRONEF » ; elle est rangée sur le dossier, d'où son numéro `attestations[0].reference`, imprimé
  « 0061/AUT/AER/ARCEP/2026 ». Quand la conclusion de l'étude commence par « Avis défavorable », un
  bandeau rouge la signale comme à ne pas signer en l'état. Les vérifications de l'ancien écran
  (`verifications[]`) ne sont pas imprimées.

**À faire valider par le métier** : le titre, le format du numéro (`AUT/AER`), le texte juridique
proposé (loi n°026/2018 ; aéronef et équipements désignés ; trafic et restriction de parcours ;
modification soumise à nouvelle demande ; règles du service mobile aéronautique ; incessible ;
retrait possible) et la durée de validité (`DUREE_VALIDITE`, « Cinq (05) ans renouvelable », reprise
du Réseau faute de mention au formulaire).

Vérifié avec JasperReports 6.21.2 sur six exemples (`exemples/aeronef/`), dans les trois modes, sans
échec ni « null » imprimé : un dossier courant et un dossier signé tiennent sur une page pour les
quatre modèles, la fiche et l'ordre de recette du dossier signé totalisant 200 000 FCFA (« deux cent
mille francs CFA ») ; avec quatorze équipements, le rapport et l'autorisation passent sur deux pages,
l'en-tête du tableau répété, la conclusion restant avec les visas et le texte juridique avec les
signatures ; un dossier sans données imprime « — » partout. Générés par `python outils/gen_aeronef.py`.

## Modèles Navire (Fréquences, 22/10/2026)

Le dossier de station radioélectrique à bord d'un navire (`DemandeNavire`, circuit `processNavire`)
est refait sur le Réseau, comme l'aéronef : mêmes étapes, dépôt web, signature du Président du
Conseil de Régulation, fiche de facturation à l'Étude technique et ordre de recette commun. Ses
quatre modèles reprennent la mise en page des modèles Réseau.

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeNavire.jrxml` | `DechargeNavire` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueNavire.jrxml` | `RapportTechniqueNavire` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationNavire.jrxml` | `FicheFacturationNavire` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `AttestationNavire.jrxml` | `AttestationNavire` | l'écran du dossier (`detail-navire`), aux signatures |

L'ordre de recette est l'événement `OrdreRecetteNavire`, relié au modèle commun
`OrdreRecetteDrrrsTousTypes`, qui imprime déjà l'intitulé du formulaire et les lignes posées par le
back (vérifié sur les six exemples). Les modèles se déclarent au kernel comme ceux du Réseau : PDF,
mêmes trois ressources (`arcepLogo`, `RGUTJ`, `logo-arcep-1`), événements sur la classe
`DemandeNavire`.

**Frais : les deux postes de l'annexe tarifaire** (décision du 22/10/2026). Frais de dossier,
200 000 FCFA « par navire », et redevance annuelle, 700 000 FCFA « payable après que l'ARCEP a jugé
le dossier conforme » : arrêtés au dépôt d'après le référentiel (`FRAIS_DOSSIER_DRRRS` / `NAVIRE` et
`REDEVANCE_DRRRS` / `NAVIRE`, à créer avec ces montants), la première annuité facturée avec les frais
sur la fiche et l'ordre de recette (900 000 FCFA), comme celle des installateurs. Le back pose les deux
lignes (`lignesFacturation[]`, codes comptables `FRAIS_DOSSIER_DRRRS` et `REDEVANCE_NAVIRE` de
`CODE_COMPTABLE`) sur `data` à l'Étude et à l'Ordre de recette ; sans elles, la fiche compose les mêmes
deux lignes. Les frais de dossier s'ajustent à l'Étude technique, avec un motif (`commentaireFrais`).

Données propres au navire (racine : `DemandeNavireOutputDTO`) :

- le navire : `nomNavire`, `immatriculationNavire`, la situation antérieure `possedaitNavireRadio`
  (et `numeroAutorisation`), les autorisations déjà obtenues `autorisationsAnterieures[].reference` ;
- la station : le lieu d'implantation (`province`, `localite`, `quartier`, coordonnées `latitude` et
  `longitude` en degrés décimaux), `motifImplantation` et `typeStation` (« Autre » avec leur
  précision), `bandeFrequencesExploitee`, le trafic à écouler (mêmes champs que l'aéronef) ;
- les équipements de bord `equipements[]` (`designation`, `marque`, `typeMateriel`, `puissance`,
  `bandesFrequences`, `aisAsn`) : un tableau au rapport et à l'autorisation, colonne AIS / ASN
  comprise, leur nombre à la décharge ;
- la décharge tient le navire (nom et immatriculation) sur une ligne et imprime les deux postes de
  l'annexe, la redevance « payable après que l'ARCEP a jugé le dossier conforme » ;
- l'autorisation s'intitule « AUTORISATION D’EXPLOITATION DE STATION RADIOÉLECTRIQUE À BORD D’UN
  NAVIRE » ; elle est rangée sur le dossier, d'où son numéro `attestations[0].reference`, imprimé
  « 0071/AUT/NAV/ARCEP/2026 ». Quand la conclusion de l'étude commence par « Avis défavorable », un
  bandeau rouge la signale comme à ne pas signer en l'état.

**À faire valider par le métier** : le titre, le format du numéro (`AUT/NAV`), le texte juridique
proposé (loi n°026/2018 ; navire et équipements désignés ; trafic ; modification soumise à nouvelle
demande ; règles du service mobile maritime ; redevance annuelle ; incessible ; retrait possible) et
la durée de validité (`DUREE_VALIDITE`, « Cinq (05) ans renouvelable », reprise du Réseau faute de
mention au formulaire).

Vérifié avec JasperReports 6.21.2 sur six exemples (`exemples/navire/`), dans les trois modes, sans
échec ni « null » imprimé : un dossier courant et un dossier signé tiennent sur une page pour les
quatre modèles, la fiche et l'ordre de recette du dossier signé totalisant 900 000 FCFA (« neuf cent
mille francs CFA ») ; avec quatorze équipements, le rapport et l'autorisation passent sur deux pages,
la conclusion restant avec les visas et le texte juridique avec les signatures ; un dossier aux
limites (tous les textes longs, renouvellement) fait passer la confirmation de réception de la
décharge en page 2, d'un bloc ; un dossier sans données imprime « — » partout. Générés par
`python outils/gen_navire.py`.

## Modèles Déclaratif (Fréquences, 22/10/2026)

La déclaration des activités relevant du régime déclaratif (`DemandeDeclaratif`, circuit
`processDeclaratif`) est refaite sur le Réseau, comme le navire : mêmes étapes, dépôt web,
signature du Président du Conseil de Régulation, fiche de facturation à l'Étude technique et ordre
de recette commun. Son livrable est un **certificat d'enregistrement**, et non une autorisation.

| Fichier | Nom du modèle au kernel | Produit par |
|---|---|---|
| `DechargeDeclaratif.jrxml` | `DechargeDeclaratif` | l'**événement** du même nom, sur « Accepter » de la Numérotation |
| `RapportTechniqueDeclaratif.jrxml` | `RapportTechniqueDeclaratif` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `FicheFacturationDeclaratif.jrxml` | `FicheFacturationDeclaratif` | l'**événement** du même nom, sur « Pour Validation » de l'Étude Technique |
| `AttestationDeclaratif.jrxml` | `AttestationDeclaratif` | l'écran du dossier (`detail-declaratif`), aux signatures |

L'ordre de recette est l'événement `OrdreRecetteDeclaratif`, relié au modèle commun
`OrdreRecetteDrrrsTousTypes`, qui imprime déjà l'intitulé du formulaire et les lignes posées par le
back (vérifié sur les six exemples ; il garde ses libellés communs, « Titulaire de l'autorisation »
et « Nature de la demande »). Les modèles se déclarent au kernel comme ceux du Réseau : PDF, mêmes
trois ressources (`arcepLogo`, `RGUTJ`, `logo-arcep-1`), événements sur la classe `DemandeDeclaratif`.

**Frais : les montants fixes de la catégorie** (décisions du 22/10/2026). Le formulaire n'a pas de
rubrique de catégorie, mais son annexe (page 7) tarife douze activités (`CategorieDeclaratif`). La
catégorie se choisit au formulaire et est exigée à la soumission ; le back arrête au dépôt, d'après le
référentiel, tous les montants FIXES de sa ligne, facturés ensemble sur la fiche et l'ordre de
recette : frais d'instruction (`FRAIS_DOSSIER_DRRRS`), contrepartie financière à l'attribution de la
déclaration (`CONTREPARTIE_DRRRS`, quand l'annexe en fixe une) et première annuité de la redevance
annuelle (`REDEVANCE_DRRRS`, quand l'annexe en fixe le montant) ; clé `DECLARATIF_<catégorie>`, à
créer avec les montants de l'annexe. Les contributions en pourcentage du chiffre d'affaires restent
hors dossier. Le back pose les lignes (`lignesFacturation[]`, codes comptables `FRAIS_DOSSIER_DRRRS`,
`CONTREPARTIE_DECLARATIF` et `REDEVANCE_DECLARATIF` de `CODE_COMPTABLE`) à l'Étude et à l'Ordre de
recette ; sans elles, la fiche compose les mêmes. Une catégorie corrigée à la saisie fait reprendre
les montants.

Données propres à la déclaration (racine : `DemandeDeclaratifOutputDTO`) :

- la déclaration : `typeEnregistrement` (et `numeroCertificat` d'une modification), `categorie`, la
  clientèle cible (`clienteleGrandPublic`, `clienteleProfessionnels`, `clienteleOperateurs`), la
  couverture (`typeCouverture`, `provinces`), au rapport les moyens propres (réseau de collecte, cœur
  de réseau, plateformes, produits de gros, chacun avec sa description) et `tarifUsagers` ;
- les services déclarés `services[]` (`typeService`, `precisionAutre`, `calendrier`) et les
  infrastructures `infrastructures[]` (`typeInfrastructure`, `precisionDetail`) : des tableaux au
  rapport, les services au certificat et, en clair, à la décharge ; les sous-jeux reçoivent
  `LIBELLES` pour traduire leurs énumérations ;
- la décharge s'intitule « ACCUSÉ DE RÉCEPTION DE DÉCLARATION » ; la ligne « Nature d'activité » du
  Réseau y porte la forme juridique et la boîte postale ; la fiche nomme le redevable « Déclarant » ;
- le certificat s'intitule « CERTIFICAT D’ENREGISTREMENT — RÉGIME DÉCLARATIF » ; il est rangé sur le
  dossier, d'où son numéro `attestations[0].reference`, imprimé « 0081/CE/RD/ARCEP/2026 ». Quand la
  conclusion de l'étude commence par « Avis défavorable », un bandeau rouge le signale comme à ne pas
  signer en l'état.

**À faire valider par le métier** : le titre, le format du numéro (`CE/RD`), le texte juridique
proposé (loi n°026/2018 ; activités et services enregistrés ; déclaration modificative ; contributions
et redevances de la catégorie ; incessible ; retrait possible), la durée de validité (`DUREE_VALIDITE`,
« Cinq (05) ans renouvelable », reprise du Réseau) et les libellés courts des douze catégories.

Vérifié avec JasperReports 6.21.2 sur six exemples (`exemples/declaratif/`), dans les trois modes,
sans échec ni « null » imprimé : un dossier courant et un dossier signé tiennent sur une page pour les
quatre modèles, la fiche et l'ordre de recette du dossier signé totalisant 800 000 FCFA (« huit cent
mille francs CFA ») et ceux d'un kiosque 35 000 FCFA (frais ajustés et redevance) ; avec quatorze
services, le rapport et le certificat passent sur deux pages, la conclusion restant avec les visas et
le texte juridique avec les signatures, et la confirmation de réception de la décharge passe en page 2,
d'un bloc ; un dossier sans données imprime « — » partout. Générés par `python outils/gen_declaratif.py`.

# IddoPharm (JavaFX + MySQL)

Plateforme Desktop de gestion d'officine pharmaceutique (inspirée de l'écosystème Meditect en Afrique), développée en **Java (JavaFX)** avec persistance **MySQL 8+**.

## Comptes et mot de passe oublié

- Au premier lancement, **S'inscrire** crée l'unique compte administrateur (nom, identifiant, mot de passe, e-mail, numéro et photo de la CNI).
- L'administrateur crée ensuite les autres comptes dans **Paramètres > Equipe & Rôles**. Personne d'autre ne peut devenir administrateur.
- **Mot de passe oublié ?** (administrateur) : identifiant, e-mail et numéro de CNI doivent correspondre. La photo de la CNI est conservée, elle n'est pas comparée automatiquement. Après 5 erreurs, la récupération est bloquée 15 minutes.

## Base prête et import Excel

- Sur un poste neuf, la base se crée toute seule avec 100 produits courants, sans stock. Les prix sont indicatifs.
- **Paramètres > Sauvegarde > Importer Excel ou CSV** : colonnes Nom (obligatoire), DCI, Dosage, Forme, Catégorie, Code-barres, Prix achat, Prix vente, Quantité, Péremption, Lot. Une quantité sans date de péremption n'est pas importée. Un modèle à remplir est proposé.

## Fonctionnalités implémentées
- **Point de Vente (POS / Comptoir)** :
  - Recherche instantanée par nom commercial, DCI ou code-barres.
  - Suggestions automatiques d'équivalents de même DCI disponibles en stock.
  - Gestion des patients assurés et calcul automatique du **tiers-payant** (part assurance / net patient).
  - Multi-modes de paiement : **Espèces**, **Mobile Money** (Wave, Orange Money, MTN MoMo, Moov, M-Pesa), **Carte**, **Tiers-Payant 100%**, **Mixte**.
  - Génération et aperçu immédiat du ticket de caisse.
- **Gestion des Stocks & Péremptions (FEFO)** :
  - Déduction automatique des lots selon la règle **FEFO** (*First Expired, First Out*) dans une transaction MySQL ACID.
  - Blocage des lots expirés, alertes péremption `< 90 jours` et alerte stock critique.
  - Contrôle et traçabilité d'authenticité des lots (`VERIFIE`, `A_VERIFIER`, `SUSPECT`).
- **Résilience Hors-Ligne** :
  - Cache local du catalogue (`%USERPROFILE%\.papaver-pharma\medications_cache.json`).
  - File d'attente persistante des ventes hors-ligne (`offline_queue.json`) avec synchronisation idempotente (`client_tx_uuid`) dès le retour de MySQL.
- **Multi-Devises Configurable** :
  - XOF / XAF (FCFA), MAD, DZD, TND, GNF, CDF, EUR, USD + ajout/modification des devises et taux de change dans **Paramètres & Devises**.
- **Grossistes & Commandes** :
  - Gestion des grossistes répartiteurs et réception des commandes générant automatiquement les lots en stock.
- **Sécurité & Audit** :
  - Authentification PBKDF2-HMAC-SHA256 salée avec rôles (`ADMIN`, `PHARMACIEN`, `CAISSIER`, `GESTIONNAIRE_STOCK`) et journal d'audit.

## Nouveautés (décembre 2026)
- **Caisse & Clôture** : ouverture avec fond de caisse (Caisse 1, 2...), encaissement impossible sans caisse ouverte, clôture avec comptage des espèces et écart, récapitulatif imprimable (ticket Z), historique des clôtures, ventes par mode de paiement filtrables par période / caisse / employé.
- **Facturation tiers-payant** (Patients & Assurances) : soldes par organisme, bordereaux par assureur et période, impression / export, enregistrement des remboursements (partiels ou totaux).
- **Vente à l'unité** : champ « Unités par boîte » (et prix unitaire optionnel) sur la fiche produit, boutons « + Boîte » / « + Unité » au comptoir, stock affiché en « boîtes + unités ».
- **Inventaire physique** (Stocks & Inventaire) : feuille de comptage imprimable, validation en une fois, ajustements unitaires avec motif (casse, perte...), historique et valeur du stock.
- **Rapports & Analyses** : courbe du CA, répartition par mode de paiement, marges par produit, ventes par employé ; exports Excel (CSV) et impression / PDF (imprimante « Microsoft Print to PDF »).
- Les nouvelles tables et colonnes sont ajoutées automatiquement à une base existante au démarrage.

## Images et emplacements des produits
- Chaque produit peut avoir sa photo : **Stocks**, sélectionner le produit puis **Photo** (ou clic droit) pour l'ajouter depuis un fichier, coller une image copiée, la chercher sur internet ou la supprimer. Elle est mise sur fond blanc. Sans photo, un carré « Photo à ajouter » s'affiche.
- Chaque produit a un **emplacement**, par exemple `A-03` : zone A, casier 3. La recherche accepte le nom, la DCI, la zone (« Paludisme ») ou l'emplacement.

| Code | Zone | Code | Zone |
|---|---|---|---|
| A | Douleurs et fièvre | F | Rhume, toux et respiration |
| B | Paludisme | G | Cœur et tension |
| C | Parasitologie | H | Diabète et hormones |
| D | Infectiologie | I | Peau |
| E | Digestion | J | Enfants et vitamines |

- **Stocks > Ajouter les 100 produits types** ajoute 10 produits courants par zone (`src/main/resources/catalogue/produits-types.csv`), sans stock. Les produits existants ne sont pas modifiés. Les prix sont indicatifs : à vérifier avant de vendre.

## Sauvegarde, export et import
**Paramètres > Sauvegarde** (administrateur) :
- **.sql** : copie complète, la seule qui permet de tout restaurer.
- **Excel (.xlsx)** et **Access (.accdb)** : pour travailler les données ailleurs, sans les mots de passe ni les photos. Ces fichiers ne peuvent pas être réimportés.
- **Importer (.sql)** : remplace toutes les données. Le fichier est d'abord essayé dans une base provisoire, puis la base actuelle est sauvegardée dans `%USERPROFILE%\.papaver-pharma\sauvegardes`. Si l'import échoue, elle est remise en place.

Ces fichiers contiennent des données de patients : conservez-les en lieu sûr.

## Partager la base de produits
**Paramètres > Sauvegarde > Partager la base de produits** crée un fichier .zip (produits, prix, photos et, au choix, stock), sans patients, ventes ni comptes. Une autre pharmacie l'importe au lieu de saisir les produits un par un : seuls les produits absents sont ajoutés, et le stock n'est repris que pour un produit sans aucun lot.

## Comptes
Au premier lancement, l'application fait créer le compte administrateur ; les autres comptes se créent dans **Paramètres > Equipe & Roles**. Les anciennes installations peuvent encore avoir des comptes d'exemple (`admin` / `admin123`, etc.) : leur mot de passe doit être remplacé à la prochaine connexion.

## Base de données
L'installateur Windows contient un MySQL réduit (`packaging/prepare-mysql.ps1`). Sur un PC neuf, la base est créée toute seule dans `%USERPROFILE%\.papaver-pharma\mysql` ; elle n'est accessible que depuis ce PC, démarre et s'arrête avec l'application. Une installation déjà reliée à un serveur MySQL garde sa configuration. Pour partager les données entre plusieurs postes, il faut un serveur MySQL commun (**Configurer MySQL**).

## Droits par rôle
| Rôle | Peut agir sur | Peut seulement consulter |
|---|---|---|
| Administrateur | tout | |
| Pharmacien | tout, sauf les paramètres et les utilisateurs | |
| Caissier / Vendeur | vente, sa caisse, patients | tableau de bord, rapports (sans les marges), stocks, tickets |
| Gestionnaire de stock | stocks, grossistes et commandes | tableau de bord, rapports (sans les marges) |
| Consultation | rien | tableau de bord, rapports (sans les marges), stocks |

Les écrans interdits n'apparaissent pas dans le menu.

## Alerte de stock faible
Dès qu'un produit a **5 boîtes ou moins**, un bandeau rouge s'affiche avec le son d'avertissement de Windows. Chaque produit sonne une fois, puis une seconde fois s'il tombe en rupture. Le seuil se règle dans **Paramètres > Officine**. Le « seuil de commande » de chaque fiche produit reste séparé : il sert à la liste des stocks bas du tableau de bord.

## Lancement rapide
1. Assurez-vous que **MySQL Server 8+** est démarré (`127.0.0.1:3306`).
2. Lancez `run.bat` (ou `mvn javafx:run`).
3. Si vos identifiants MySQL diffèrent de `root` / mot de passe vide, cliquez sur **Configurer MySQL...** sur l'écran de connexion (les paramètres sont sauvegardés dans `%USERPROFILE%\.papaver-pharma\db.properties`). Le schéma (`schema.sql`) et les données initiales (`seed.sql`) s'installent automatiquement au premier lancement.

## Publier une nouvelle version (mise à jour automatique)
Les postes installés vérifient au démarrage (puis toutes les 6 heures) s'il existe une version plus récente sur les *Releases* GitHub de ce dépôt.
- Si personne n'est connecté, la mise à jour se télécharge, s'installe et l'application redémarre toute seule.
- Si une session est ouverte, un bandeau vert propose « Mettre à jour maintenant » ; sinon elle s'installe au prochain démarrage.

Pour publier une version, il suffit de pousser une étiquette :

```
git tag v1.2.0
git push origin v1.2.0
```

Le workflow GitHub Actions `.github/workflows/release.yml` compile, lance les tests, construit `IddoPharm-1.2.0.exe` (première installation) et `IddoPharm-1.2.0.msi` (utilisé par la mise à jour automatique, avec son empreinte SHA-256) puis crée la Release. Le dépôt doit rester **public** pour que les postes puissent télécharger les mises à jour.

## Licence : essai de 15 jours puis activation annuelle
- À la première utilisation, IddoPharm fonctionne **15 jours** en version d'essai (bandeau orange avec le nombre de jours restants).
- Ensuite, l'écran d'activation remplace la connexion. Il affiche l'**identifiant du poste** (ex. `908H-Q9YQ-N0GP`) que le client communique au support.
- Le code d'activation est valable **1 an** (date de fin incluse dans le code), uniquement sur ce poste. 30 jours avant la fin, un bandeau invite à renouveler.
- Les données ne sont jamais supprimées : seule l'utilisation est bloquée jusqu'à l'activation.
- Le support affiché sur l'écran d'activation se règle dans `src/main/resources/papaver.properties` (`support.phone`, `support.email`, et `support.whatsapp` pour les boutons WhatsApp, plusieurs numéros séparés par des virgules).

### Côté admin : générer un code
1. Lancez `license-admin.bat`.
2. Saisissez l'identifiant du poste et le nom du client, son numéro WhatsApp, puis **Générer le code** et **Envoyer par WhatsApp** : le message est prêt, il reste à l'envoyer. Le client peut coller le message entier dans l'écran d'activation.
3. Pour un renouvellement, l'outil propose automatiquement un an à partir de la fin de la licence en cours.

Les codes sont signés avec une clé privée Ed25519 conservée **uniquement** sur le poste de l'éditeur : `%USERPROFILE%\.papaver-admin\licence-privee.key`. **Sauvegardez ce fichier** (clé USB, coffre-fort) et ne le publiez jamais : sans lui, plus aucun code ne peut être généré. L'historique des codes émis est dans `%USERPROFILE%\.papaver-admin\licences-emises.csv`.

## Installateur Windows en local (.exe)
Normalement inutile : GitHub construit l'installateur à chaque version (voir plus haut). Pour un test local :
1. Prérequis : JDK 21+ (fournit `jpackage`) et **WiX Toolset 3.14**. Il suffit de décompresser `wix314-binaries.zip` (publié sur https://github.com/wixtoolset/wix3/releases) dans `%USERPROFILE%\tools\wix314`, ou de définir `WIX_HOME` vers ce dossier.
2. Lancez `package.bat` (ou `package.bat 1.1.0` pour une autre version).
3. L'installateur est généré dans `dist-build\installer\IddoPharm-<version>.exe`. Java et MySQL y sont intégrés : il n'y a rien d'autre à installer sur le poste.

L'installation se fait pour l'utilisateur courant (sans droits administrateur), avec un raccourci dans le menu Démarrer et, au choix, sur le Bureau. Pour une mise à jour, générez une version supérieure et installez-la par-dessus : l'ancienne est remplacée.

## Page web de téléchargement
Le dossier `site/` contient la page publique (GitHub Pages, branche `gh-pages`). Après une modification : `git subtree push --prefix site origin gh-pages`. Le bouton de téléchargement suit tout seul la dernière version publiée.

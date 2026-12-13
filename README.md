# Papaver-Pharma (JavaFX + MySQL)

Plateforme Desktop de gestion d'officine pharmaceutique (inspirée de l'écosystème Meditect en Afrique), développée en **Java (JavaFX)** avec persistance **MySQL 8+**.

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

## Comptes de démonstration
- `admin` / `admin123` (Administrateur)
- `pharmacien` / `pharma123` (Pharmacien)
- `caissier` / `caisse123` (Caissier)
- `stock` / `stock123` (Gestionnaire de Stock)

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

Le workflow GitHub Actions `.github/workflows/release.yml` compile, lance les tests, construit `Papaver-Pharma-1.2.0.exe` (première installation) et `Papaver-Pharma-1.2.0.msi` (utilisé par la mise à jour automatique, avec son empreinte SHA-256) puis crée la Release. Le dépôt doit rester **public** pour que les postes puissent télécharger les mises à jour.

## Licence : essai de 15 jours puis activation annuelle
- À la première utilisation, Papaver-Pharma fonctionne **15 jours** en version d'essai (bandeau orange avec le nombre de jours restants).
- Ensuite, l'écran d'activation remplace la connexion. Il affiche l'**identifiant du poste** (ex. `908H-Q9YQ-N0GP`) que le client communique au support.
- Le code d'activation est valable **1 an** (date de fin incluse dans le code), uniquement sur ce poste. 30 jours avant la fin, un bandeau invite à renouveler.
- Les données ne sont jamais supprimées : seule l'utilisation est bloquée jusqu'à l'activation.
- Le support affiché sur l'écran d'activation se règle dans `src/main/resources/papaver.properties` (`support.phone`, `support.email`).

### Côté admin : générer un code
1. Lancez `license-admin.bat`.
2. Saisissez l'identifiant du poste et le nom du client, puis **Générer le code** et **Copier le code** ; envoyez-le au client (WhatsApp, SMS, e-mail).
3. Pour un renouvellement, l'outil propose automatiquement un an à partir de la fin de la licence en cours.

Les codes sont signés avec une clé privée Ed25519 conservée **uniquement** sur le poste de l'éditeur : `%USERPROFILE%\.papaver-admin\licence-privee.key`. **Sauvegardez ce fichier** (clé USB, coffre-fort) et ne le publiez jamais : sans lui, plus aucun code ne peut être généré. L'historique des codes émis est dans `%USERPROFILE%\.papaver-admin\licences-emises.csv`.

## Installateur Windows en local (.exe)
Normalement inutile : GitHub construit l'installateur à chaque version (voir plus haut). Pour un test local :
1. Prérequis : JDK 21+ (fournit `jpackage`) et **WiX Toolset 3.14**. Il suffit de décompresser `wix314-binaries.zip` (publié sur https://github.com/wixtoolset/wix3/releases) dans `%USERPROFILE%\tools\wix314`, ou de définir `WIX_HOME` vers ce dossier.
2. Lancez `package.bat` (ou `package.bat 1.1.0` pour une autre version).
3. L'installateur est généré dans `dist-build\installer\Papaver-Pharma-<version>.exe`. Java y est intégré : le poste cible n'a besoin que d'un serveur **MySQL 8+** accessible.

L'installation se fait pour l'utilisateur courant (sans droits administrateur), avec un raccourci dans le menu Démarrer et, au choix, sur le Bureau. Pour une mise à jour, générez une version supérieure et installez-la par-dessus : l'ancienne est remplacée.

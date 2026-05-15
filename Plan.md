# Plan de mise en œuvre – Planovia

## Personnalisation de GanttProject pour la collaboration avec export manuel, authentification Firebase et bot Telegram

---

# 1. Introduction et objectifs

## Contexte

Le projet vise à adapter l’application open source GanttProject pour permettre une collaboration simple entre les membres d’une équipe projet.

Les données restent majoritairement stockées localement dans la base H2 intégrée au logiciel, et seule une synchronisation manuelle (export) est déclenchée par le chef de projet pour mettre à jour une base centrale PostgreSQL.

Un bot Telegram informe les membres des changements et permet de marquer l’avancement des tâches.

L’authentification est déléguée à Firebase Auth.

---

## Contraintes de survie (issues de l’analyse préalable)

- Ne pas modifier en profondeur le moteur de GanttProject. Travailler par plugins, wrappers ou adaptateurs.
- Pas de synchronisation temps réel complexe – export manuel uniquement.
- Stocker la logique métier dans PostgreSQL, pas dans Firestore. Firebase Auth uniquement pour l’authentification.
- Backend REST simple.
- Le bot Telegram reste minimal.
- H2 local reste le maître ; la base en ligne n’est qu’une copie de référence.

---

## Fonctionnalités clés

- Interface aux couleurs de l’école (orange et blanc).
- Sidebar de navigation avec un onglet **« Projets en ligne »** et authentification **Planovia**.
- Assignation des tâches à des membres.
- Export manuel par le chef de projet → poussée des données vers PostgreSQL.
- Notifications Telegram résumant les modifications et incitant à télécharger la nouvelle version.
- Bot Telegram capable de renseigner sur la répartition des tâches et de marquer une tâche comme terminée, suspendue, etc.

---

# 2. Architecture générale

```text
┌─────────────────┐      (Export manuel)      ┌─────────────────┐
│  GanttProject   │ ───── REST API ────────►  │   Spring Boot   │
│  (JavaFX, H2)   │ ◄─── (liste projets, ─── │   Backend       │
│  Forké & thémé  │       auth)              │   PostgreSQL    │
└────────┬────────┘                          └────────┬────────┘
         │ Firebase Auth                             │ Telegram Bot API
         └──────────────────────────────────────────┘
```

## Client desktop [x]

Fork de GanttProject en JavaFX, base H2 étendue, thème orange/blanc, sidebar avec onglets locaux/en ligne.

## Backend

Spring Boot exposant une API REST, connecté à PostgreSQL (Render ou Railway).

## Authentification

Firebase Auth pour le client desktop (page web intégrée) et pour l’API (vérification de token).

## Bot Telegram

Service distinct ou intégré au backend, qui interroge la base PostgreSQL et écoute les commandes.

---

# 3. Stack technique recommandée

| Élément | Technologie |
|---|---|
| Frontend lourd | JavaFX (fork GanttProject) |
| Base locale | H2 (embarquée) |
| Backend | Spring Boot 3.x |
| Base en ligne | PostgreSQL 15 |
| Authentification | Firebase Authentication |
| Bot | Node.js ou intégré Spring Boot + TelegramBots |
| Hébergement | Render (backend + PostgreSQL) |
| Fichiers exportés | Stockage cloud (Render Disk ou S3 compatible) |

---

# 4. Plan de mise en œuvre détaillé

# Phase 0 – Mise en place et fork (1 semaine)

- Forker la version stable de GanttProject depuis le dépôt officiel.
- Configurer l’environnement de développement (JDK 17+, Maven, JavaFX).
- Identifier les points d’extension : menus, barre latérale, écouteurs de projet.

## Créer la structure de modules

- `planovia-core` : extensions du modèle de données H2.
- `planovia-ui` : personnalisation de l’interface.
- `planovia-export` : communication avec le backend.
- `planovia-auth` : intégration Firebase.

---

# Phase 1 – Base de données et backend (2 semaines)

## Conception du schéma PostgreSQL et extension du schéma H2

Voir section 5 pour le détail.

## Initialiser un projet Spring Boot avec

- `spring-boot-starter-web`
- `spring-boot-starter-data-jpa`
- `postgresql`
- `firebase-admin`

---

## Implémenter les endpoints REST

### Vérification d’authentification

```http
POST /api/auth/verify
```

Valide un token Firebase et retourne les informations utilisateur.

---

### Liste des projets accessibles

```http
GET /api/projects
```

Basé sur `ProjectMember`.

---

### Export de projet

```http
POST /api/projects/export
```

Reçoit le payload complet du projet et met à jour PostgreSQL.

---

### Récupération des tâches

```http
GET /api/projects/{id}/tasks
```

---

### Mise à jour de statut

```http
PUT /api/tasks/{uid}/status
```

---

## Sécurité

Tous les endpoints sauf `/auth/verify` nécessitent :

```text
Authorization: Bearer <token>
```

---

# Phase 2 – Authentification (1 semaine)

## Firebase

- Créer un projet Firebase.
- Activer email/mot de passe ou Google Sign-In.

---

## Côté desktop

- Ajouter un bouton **S’authentifier**.
- Ouvrir une WebView pointant vers FirebaseUI.
- Récupérer le token Firebase.
- Stocker le token localement.
- L’ajouter à chaque appel API.

---

## Côté backend

Utiliser :

```java
FirebaseAuth.getInstance().verifyIdTokenAsync()
```

---

# Phase 3 – Personnalisation de GanttProject (3 semaines)

# Thème

Modifier les feuilles CSS JavaFX :

- bleu
- Blanc cassé : `#FFF8F0`

---

# Sidebar

Deux onglets :

- Projets locaux
- Projets en ligne

## Projets en ligne

### Non authentifié

Afficher :

```text
Veuillez vous authentifier
```

avec bouton **S’authentifier**.

### Authentifié

Afficher les projets récupérés via API.

---

# Modèle local H2

## Ajouter la table User

```sql
CREATE TABLE IF NOT EXISTS User (
    id              VARCHAR NOT NULL PRIMARY KEY,
    name            VARCHAR NOT NULL,
    telegram_number VARCHAR,
    priority        INTEGER DEFAULT 0,
    role            VARCHAR DEFAULT 'MEMBER'
);
```

---

## Ajouter la table TaskAssignment

```sql
CREATE TABLE IF NOT EXISTS TaskAssignment (
    task_uid       VARCHAR NOT NULL,
    user_id        VARCHAR NOT NULL,
    PRIMARY KEY (task_uid, user_id)
);
```

---

## Ajouter la table Project

```sql
CREATE TABLE IF NOT EXISTS Project (
    uid            VARCHAR NOT NULL PRIMARY KEY,
    name           VARCHAR NOT NULL,
    description    VARCHAR,
    last_export    TIMESTAMP,
    created_by     VARCHAR
);
```

---

# Bouton Exporter

## Fonctionnement

- Collecter :
  - tâches
  - dépendances
  - colonnes custom
  - assignations
  - membres

- Sérialiser en JSON
- Envoyer à :

```http
POST /api/projects/export
```

---

# Phase 4 – Export et notifications (2 semaines)

# Payload d’export

```json
{
  "project": { "uid": "...", "name": "..." },
  "tasks": [],
  "dependencies": [],
  "customColumns": [],
  "assignments": [],
  "members": []
}
```

---

# Synchronisation backend

## Stratégie

- `upsert`
- détection des suppressions
- journalisation via `ChangeLog`

---

# Notifications Telegram

Après export :

```text
🔄 Le projet X a été mis à jour.
Résumé des changements...
Téléchargez la nouvelle version :
<lien>
```

---

# Stockage des fichiers

- Sauvegarder le `.gan`
- Générer un lien temporaire valide 7 jours

---

# Phase 5 – Bot Telegram (2 semaines)

# Fonctionnalités

## `/start`

Associe l’utilisateur.

---

## `/tasks`

Liste des tâches.

---

## `/done <task_id>`

Marque une tâche comme terminée.

---

## `/suspend <task_id>`

Marque une tâche suspendue.

---

## `/assign <task_id> @username`

Modifie l’assignation.

---

# Intégration

Le bot :

- interroge l’API backend
- ou partage la même base PostgreSQL

---

# Notifications proactives

Le backend appelle :

```text
sendMessage
```

de l’API Telegram.

---

# Phase 6 – Intégration, tests et déploiement (2 semaines)

# Tests

## Backend

- JUnit
- Tests API REST

## End-to-end

- création projet
- assignation
- export
- notification
- commandes Telegram

---

# Déploiement

## Backend

- Render
- Railway

---

## PostgreSQL

- PostgreSQL managé Render

---

## Desktop

- `jpackage`
- Windows/macOS/Linux

---

# 5. Schéma de base de données

# 5.1 Extension H2 locale

```sql
CREATE TABLE IF NOT EXISTS Project (
    uid            VARCHAR NOT NULL PRIMARY KEY,
    name           VARCHAR NOT NULL,
    description    VARCHAR,
    last_export    TIMESTAMP,
    created_by     VARCHAR
);

ALTER TABLE Task ADD COLUMN project_uid VARCHAR;

CREATE TABLE IF NOT EXISTS User (
    id              VARCHAR NOT NULL PRIMARY KEY,
    name            VARCHAR NOT NULL,
    telegram_number VARCHAR,
    priority        INTEGER DEFAULT 0,
    role            VARCHAR DEFAULT 'MEMBER'
);

CREATE TABLE IF NOT EXISTS TaskAssignment (
    task_uid       VARCHAR NOT NULL,
    user_id        VARCHAR NOT NULL,
    PRIMARY KEY (task_uid, user_id)
);
```

---

# 5.2 PostgreSQL

```sql
CREATE TABLE project (
    uid            VARCHAR PRIMARY KEY,
    name           VARCHAR NOT NULL,
    description    TEXT,
    last_export    TIMESTAMP,
    created_by     VARCHAR,
    created_at     TIMESTAMP DEFAULT now()
);

CREATE TABLE user_account (
    id             VARCHAR PRIMARY KEY,
    name           VARCHAR NOT NULL,
    telegram_number VARCHAR UNIQUE,
    priority       INTEGER DEFAULT 0,
    role           VARCHAR DEFAULT 'MEMBER',
    firebase_uid   VARCHAR UNIQUE
);

CREATE TABLE project_member (
    project_uid    VARCHAR REFERENCES project(uid),
    user_id        VARCHAR REFERENCES user_account(id),
    PRIMARY KEY (project_uid, user_id)
);

CREATE TABLE task (
    uid                VARCHAR PRIMARY KEY,
    project_uid        VARCHAR REFERENCES project(uid),
    num                INTEGER NOT NULL,
    name               VARCHAR NOT NULL,
    color              VARCHAR,
    shape              VARCHAR,
    is_milestone       BOOLEAN DEFAULT false,
    is_project_task    BOOLEAN DEFAULT false,
    start_date         DATE NOT NULL,
    end_date           DATE,
    duration           INTEGER,
    completion         INTEGER,
    priority           VARCHAR DEFAULT '1',
    notes              TEXT,
    cost               NUMERIC(1000,2)
);

CREATE TABLE task_custom_column (
    task_uid   VARCHAR REFERENCES task(uid),
    column_id  VARCHAR NOT NULL,
    column_value VARCHAR,
    PRIMARY KEY (task_uid, column_id)
);

CREATE TABLE task_dependency (
    dependee_uid VARCHAR REFERENCES task(uid),
    dependant_uid VARCHAR REFERENCES task(uid),
    type         VARCHAR NOT NULL,
    lag          INTEGER NOT NULL,
    hardness     VARCHAR NOT NULL,
    PRIMARY KEY (dependee_uid, dependant_uid)
);

CREATE TABLE task_assignment (
    task_uid VARCHAR REFERENCES task(uid),
    user_id  VARCHAR REFERENCES user_account(id),
    PRIMARY KEY (task_uid, user_id)
);

CREATE TABLE change_log (
    id          SERIAL PRIMARY KEY,
    project_uid VARCHAR REFERENCES project(uid),
    description TEXT NOT NULL,
    changed_at  TIMESTAMP DEFAULT now()
);
```

---

# 6. Détails UI/UX

# Palette

| Élément | Couleur |
|---|---|
| Fond principal | `#FFF8F0` |
| Sidebar/Boutons | `#FF7F00` |
| Texte | sombre |

---

# Sidebar

## Onglets

- Projets locaux
- Projets en ligne

---

# Assignation

Dans la boîte de dialogue d’une tâche :

```text
Assigné à :
[ ] Alice
[ ] Bob
[ ] Charlie
```

---

# Bouton Exporter

Icône :

```text
☁⬆
```

---

# 7. Considérations de sécurité

- HTTPS obligatoire.
- Vérification des rôles avant export.
- Vérification des permissions Telegram.
- Liens temporaires signés pour les fichiers exportés.

---

# 8. Déploiement

# Variables d’environnement

```env
DATABASE_URL=
FIREBASE_CONFIG=
TELEGRAM_BOT_TOKEN=
```

---

# Client desktop

Génération :

```text
jpackage
```

---

# Page d’authentification

- Firebase Hosting
- ou Render

---

# 9. Livrables et calendrier indicatif

| Phase | Durée | Jalons |
|---|---|---|
| 0. Fork & setup | 1 sem. | Build OK |
| 1. Backend + DB | 2 sem. | API export fonctionnelle |
| 2. Authentification | 1 sem. | Login Firebase |
| 3. UI + modèle local | 3 sem. | Sidebar + export |
| 4. Export & notifs | 2 sem. | Notifications Telegram |
| 5. Bot Telegram | 2 sem. | `/tasks`, `/done`, `/suspend` |
| 6. Intégration & déploiement | 2 sem. | Démo finale |

---

# 10. Règles d’or pour la réussite

- Ne pas casser GanttProject.
- Pas de synchronisation automatique.
- Base online simple.
- Bot Telegram léger.
- Itérations courtes et testables.
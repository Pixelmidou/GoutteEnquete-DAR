<div align="center">
   
# GoutteEnquête

### 🌐 [Live Demo — goutte-enquete-demo.onrender.com](https://goutte-enquete-demo.onrender.com/)

---

</div>

### Observer les débits. Coordonner les tests. Comprendre les anomalies.

**Mini-projet — Développement d’applications réparties**  
**Yassine Lamouchi & Mohamed Khabou · LSI3 2.1 · Année universitaire 2026/2027**  
Faculté des Sciences de Sfax

Application Java à interface web pour conduire une enquête sur une consommation d’eau anormale. **Sockets UDP + RMI + JMS + JNDI, sans CORBA.** Docker est facultatif pour le lancement local et fournit un déploiement réellement multiprocessus.

> Ce dépôt contient le **code source, les tests et la documentation technique de lancement**. Le rapport PDF, les diapositives et la capsule vidéo ne font pas partie de cette étape.
>
> **Simulation pédagogique explicite :** aucun compteur réel, aucune commande de vanne physique, aucun diagnostic de fuite garanti. Les mesures et profils du campus sont synthétiques. Seule la météo facultative est obtenue par une API externe réelle.

---

## 1. Démarrage le plus simple : IntelliJ IDEA

### Prérequis

- **JDK 17 ou supérieur** (17 et 21 conviennent ; JDK 17 utilisé pour les tests).
- IntelliJ IDEA, Community ou Ultimate.
- Internet **au premier import** pour récupérer les dépendances Maven.
- Navigateur récent.

**Pas besoin d’installer Maven, Node.js, ActiveMQ, une base de données ou Docker pour ce mode.**

1. Décompresser le projet dans un dossier accessible en écriture.
2. IntelliJ → **Open** → sélectionner `pom.xml` → **Open as Project**.
3. Choisir **Project SDK = JDK 17 ou 21** et laisser Maven synchroniser.
4. Lancer la configuration **GoutteEnquete - Tout en un**.
   - Si elle n’apparaît pas : ouvrir `GoutteApplication.java` et cliquer sur ▶ à côté de `main`.
   - Lancer comme **Application Java**, pas comme une configuration « Spring » nécessitant Ultimate.
5. Attendre `GoutteEnquête ready` dans les logs.
6. Ouvrir **http://localhost:8080**.

Le mode `all` crée le broker, le registre RMI, le service, le collecteur UDP et les simulateurs dans une JVM. **Les accès RMI passent néanmoins par un stub réseau et JMS par TCP** : ce ne sont pas des appels directs déguisés.

### Comptes de démonstration

| Identifiant    | Rôle                                    | Mot de passe par défaut |
| -------------- | --------------------------------------- | ----------------------- |
| `coordinateur` | Coordination et commandes de simulation | `Goutte2027!`           |
| `yassine`      | Agent : ses propres tests               | `Goutte2027!`           |
| `mohamed`      | Agent : ses propres tests               | `Goutte2027!`           |

Les boutons de comptes préremplissent le mot de passe **de démonstration par défaut**. Si `GE_DEMO_PASSWORD` a été changé, saisir la nouvelle valeur manuellement.

Français et thème sombre au premier accès. Langue et thème sont ensuite conservés dans le navigateur. L’arabe active une vraie disposition **RTL**. Les polices sont embarquées, sans CDN.

### Alternative terminal, sans Maven installé

```bash
# Linux / macOS
./mvnw spring-boot:run

# Windows PowerShell / cmd
.\mvnw.cmd spring-boot:run
```

Ou utiliser `scripts/start-local.sh` / `scripts/start-local.cmd` (construction puis exécution du JAR).

---

## 2. Docker : les quatre composants dans des processus séparés

Prérequis unique pour ce mode : **Docker Engine + Compose v2**, ou Docker Desktop démarré.

```bash
docker compose up --build -d --wait
# puis http://localhost:8080

docker compose logs -f
docker compose down
```

Compose crée :

| Service     | Responsabilité                                                          | Stockage             |
| ----------- | ----------------------------------------------------------------------- | -------------------- |
| `broker`    | ActiveMQ, messages JMS persistants                                      | volume `broker-data` |
| `core`      | RMI, réception UDP, invariants, H2 et outbox                            | volume `core-data`   |
| `web`       | HTTP, sessions, contrôle des rôles, SSE, client RMI et consommateur JMS | sessions en mémoire  |
| `simulator` | Six compteurs signés, envoi UDP, lecture du plan de simulation par RMI  | aucun                |

Seul HTTP est publié, sur `127.0.0.1:8080`. Les ports RMI, UDP et ActiveMQ restent dans le réseau Compose. Les conteneurs tournent avec un utilisateur non root et les capacités Linux supprimées. Les healthchecks sont des vérifications TCP de démarrage, **pas une certification de santé métier**.

Le téléchargement des images et la première construction nécessitent Internet. Les lancements suivants utilisent les images locales. Le frontend n’effectue aucun appel à `localhost` : tous ses échanges utilisent des URL relatives.

### Personnalisation facultative

Copier `.env.example` vers `.env`. Les valeurs par défaut permettent une démonstration locale immédiate, **pas une exposition publique sécurisée**.

```dotenv
GE_WEB_PORT=8081
GE_WEATHER=false
# Remplacer aussi les trois secrets et le mot de passe utilisateur avant exposition.
```

- L’accès sortant du service web à Open-Meteo reste facultatif.
- `docker compose down` conserve les volumes.
- **Attention :** `docker compose down -v` efface les données et les messages.
- Ne pas lancer en même temps le mode local sur le même port HTTP.
- Un seul service `web` et un seul `core` sont prévus. Ne pas utiliser `--scale web=...` : l’abonnement durable a un client ID fixe, les sessions sont en mémoire et le cœur constitue l’autorité unique.

### Démonstration de panne du broker

```bash
docker compose stop broker
# Lancer une commande dans l’interface : elle est persistée dans H2 + outbox.
# Le polling continue à lire l’état via RMI ; les notifications JMS sont retardées.
docker compose start broker
# Les événements en attente sont publiés lors des tentatives périodiques.
```

Les commandes validées ne dépendent pas d’une disponibilité immédiate de JMS. Si le cœur est indisponible, les mutations sont désactivées côté interface et les dernières données sont signalées comme anciennes.

---

## 3. Démonstration fonctionnelle en deux minutes

1. Se connecter comme `coordinateur` et laisser arriver au moins trois relevés (environ 6 s).
2. **Simuler une anomalie → B2**. L’injection ajoute **7,8 L/min** au profil de ce secteur.
3. Après trois relevés anormaux, un incident apparaît.
4. **Incidents → Enquêter → B2**. Le secteur est virtuellement isolé.
5. Dans un autre navigateur/profil, se connecter comme `mohamed` et tenter un test sur **B1** : le serveur répond `SECTOR_LOCKED`.
6. Un test sur **A1** reste possible : le verrou ne bloque pas l’autre bâtiment.
7. Après au moins **8 s** et **trois mesures après 2 s de stabilisation**, analyser le test B2.
8. Constater la baisse observée et son explication. Elle oriente l’enquête sans prouver seule une fuite.
9. **Simuler la réparation** de B2. Attendre trois mesures normales.
10. **Vérifier & clôturer** l’incident.
11. Consulter le **Journal d’activité**, exporter son CSV et ouvrir **Architecture & API** pour les compteurs réels.

Un test a un bail de **90 secondes**. À son expiration, le secteur est libéré automatiquement. Un agent ne peut terminer/annuler que son propre test ; le coordinateur peut intervenir sur tous.

### Tester les données périmées

**Réseau & capteurs → Suspendre les capteurs**. Après plus de 8 s sans relevé, les capteurs passent en données périmées. Un nouveau test sur ces données est refusé. Reprendre les capteurs pour rétablir les relevés.

### Réinitialiser

**Guide → Réinitialiser le scénario** : supprime mesures, incidents et enquêtes, mais conserve le journal et les reçus d’idempotence. Aucun test ne doit être actif. Le scénario repart sans anomalie.

---

## 4. Architecture et technologies effectivement implémentées

```text
                        Navigateur (FR / EN / AR, sombre / clair)
                                      │ HTTP + SSE
                              Passerelle web Java
                                │             ▲
                           RMI / Registry     │ Topic + Queue JMS
                                ▼             │
                            Cœur métier ◀──▶ ActiveMQ
                                │             ▲
                       transaction H2         │ JNDI lookup
                      état + outbox ──────────┘
                                ▲
                         Collecteur UDP
                                ▲ JSON + HMAC-SHA256
                      Six compteurs simulés
                      (plan lu par RMI)
```

| Technologie        | Preuve dans le code                                          | Responsabilité                                                                                   |
| ------------------ | ------------------------------------------------------------ | ------------------------------------------------------------------------------------------------ |
| **Sockets UDP**    | `RuntimeCluster.startCore()`, `simulate()`, `SensorSecurity` | DatagramSocket, six sources logiques, JSON, signature, séquence, fraîcheur                       |
| **RMI**            | `WaterService`, `RemoteGateway`, `InvestigationEngine`       | Interface distante, Registry, export sur port fixe, appels réseau, erreurs distantes             |
| **JMS**            | `JmsHub`, outbox dans `StateRepository`                      | TextMessage, Topic, Queue, abonnement durable, sessions transactionnelles et acquittement client |
| **JNDI**           | Constructeur de `JmsHub`                                     | InitialContext et trois lookup effectifs, ressources nommées                                     |
| **Docker**         | `Dockerfile`, `compose.yaml`                                 | Réseau privé, services distincts, volumes, utilisateur non root                                  |
| **API externe**    | `WeatherService`                                             | Appel HTTPS réel à Open-Meteo, URL fixe, timeouts, cache, repli hors ligne                       |
| **Sécurité web**   | `SecurityConfig`                                             | BCrypt, sessions, rôles, CSRF, CSP, cookies HttpOnly/SameSite                                    |
| **Persistance**    | `StateRepository`                                            | H2 embarqué, transactions SQL et outbox                                                          |
| **Temps réel web** | `ApiController`, `app.js`                                    | SSE, heartbeat et relecture canonique ; polling de secours                                       |
| **Qualité**        | `src/test`, `scripts/e2e`, `.github/workflows`               | JUnit, tests d’intégration réels, Playwright facultatif, CI                                      |

**JNDI ne constitue pas un annuaire distant autonome.** Ici, le fournisseur ActiveMQ construit/résout les ressources JMS à partir de propriétés, puis les connexions utilisent TCP. Le registre RMI ne doit pas être présenté comme une utilisation de JNDI.

La Queue transporte des **notifications de missions**, consommées par la passerelle pour les notifications et compteurs. L’affectation canonique des missions reste une mutation RMI persistée. Cela évite deux autorités concurrentes pour la même décision.

### Fiabilité et limites des garanties

- L’instance centrale sérialise les mutations et applique les verrous de bâtiment côté serveur.
- L’état et l’événement sortant sont enregistrés dans **une même transaction H2**.
- L’outbox republie après une panne du broker ; un crash entre publication et suppression peut produire un doublon : **livraison au moins une fois**, pas « exactement une fois ».
- Le consommateur JMS déduplique ses notifications sur les **2000 derniers identifiants en mémoire**. Cette déduplication ne survit pas au redémarrage web ; elle ne modifie pas les décisions métier.
- Les commandes ont des clés d’idempotence persistées : **1000 derniers reçus au total**, séparés par utilisateur. Au-delà de cette fenêtre, l’historique de déduplication n’est plus garanti.
- Un échec réseau pendant une mutation peut laisser son résultat incertain. Relire l’état ; si un client rejoue la requête, il doit conserver sa clé initiale. L’UI ne rejoue pas automatiquement une mutation.
- UDP est volontairement non fiable. HMAC vérifie l’intégrité/authenticité d’une trame, **pas sa confidentialité**. Séquences et fenêtre temporelle limitent les doublons/rejeux ; l’historique des séquences est en mémoire et borné à 1024 flux.
- L’outbox peut croître pendant une longue panne JMS. Ce mini-projet n’ajoute pas de quota ni de système d’archivage de production.
- SSE est indicatif et sans replay par `Last-Event-ID`. L’état est relu par RMI toutes les 3 s et à la réception d’un événement.
- Les compteurs d’exécution sont réels, mais repartent à zéro au redémarrage du processus concerné.
- Les tendances ne sont enregistrées que lorsque tous les capteurs sont à jour, pour ne pas présenter une somme partielle comme une baisse réelle.

---

## 5. Modèle d’enquête et unités

- Six secteurs répartis entre bâtiments **A** et **B**.
- Chaque secteur possède un profil de référence constant, un petit bruit déterministe et une éventuelle fuite simulée.
- Incident après **3 relevés consécutifs > référence + 2 L/min**.
- Périmé après **8 secondes** sans relevé accepté.
- Trames acceptées dans une fenêtre de **±15 secondes** de l’horloge serveur ; synchroniser les machines en cas de déploiement physique.
- Le débit total est la somme des **capteurs à jour uniquement**, comme indiqué dans l’interface.
- L’excès horaire est `Σ max(0, débit − référence) × 60`, en **L/h**. C’est une extrapolation instantanée, pas un volume réellement économisé.
- Référence avant test : moyenne des relevés des **15 dernières secondes**, au moins trois.
- Débit pendant test : moyenne des relevés reçus plus de **2 secondes après son démarrage**.
- Une baisse de plus de **2 L/min** est qualifiée de significative dans ce modèle pédagogique, pas au sens d’un test statistique validé.
- Un seul test par bâtiment : hypothèse de protocole d’intervention utilisant un compteur de référence commun. Ce verrou conservateur évite des tests qui pourraient se confondre ; ce n’est pas une modélisation hydraulique complète.
- Clôture d’incident après réparation simulée, au moins trois relevés normaux récents et capteur à jour.

Les mesures, tendances, enquêtes et journal ont des historiques bornés. Les données métier sont stockées dans `data/water.mv.db`. Le broker utilise `data/broker/`. Ne pas ouvrir la même base H2 depuis deux cœurs simultanément.

### Météo externe

Open-Meteo, coordonnées fixes du campus fictif situé à **Sousse**. Aucune géolocalisation utilisateur et aucune donnée de compte n’est transmise. Timeout HTTP de 3 s, cache 10 minutes, nouvelle tentative après 1 minute en cas d’échec. Une panne météo n’empêche aucune enquête. La météo est du **contexte**, jamais une preuve de fuite. Attribution et lien vers le fournisseur dans l’interface. Respecter les conditions d’utilisation du fournisseur pour un usage non académique/commercial.

---

## 6. Tests et construction

```bash
./mvnw test          # tests unitaires + intégration réseau réelle
./mvnw verify        # tests et JAR exécutable
java -jar target/goutte-enquete-1.0.0.jar
```

Sous Windows, remplacer `./mvnw` par `.\mvnw.cmd`.

Les tests Java couvrent notamment concurrence (8 demandes simultanées), idempotence, rôles, propriétaire du test, délais, expiration, HMAC, doublons UDP, persistance/outbox, redémarrage, CSRF, login BCrypt et échanges RMI/UDP/JMS/JNDI réels. Ils utilisent d’autres ports que la démo : `21099`, `21100`, `29876/UDP`, `61626` et un port HTTP aléatoire.

Résultats JUnit après exécution : `target/surefire-reports/`.

**Vérifications de cette livraison :** **30 tests Java et 3 tests navigateur réussis**, ainsi qu’un scénario en quatre processus Java séparés. Arrêt/redémarrage réel du broker testé avec accumulation puis reprise de l’outbox. Configuration Compose validée par `docker compose config`. L’exécution des conteneurs n’a pas été vérifiée dans l’environnement de génération, qui ne dispose pas de moteur Docker ; un job CI dédié est fourni pour cette vérification sur GitHub.

### Tests navigateur facultatifs

**Node.js est nécessaire seulement pour ces tests de développement, pas pour lancer l’application.** Lancer d’abord l’application sur un scénario de démonstration que l’on accepte de réinitialiser.

```bash
cd scripts/e2e
npm ci
npx playwright install chromium
npm test
# GE_BASE_URL permet de viser un autre serveur.
```

Le scénario E2E réinitialise les données, injecte une anomalie, teste un conflit, analyse et clôture un incident. Il vérifie aussi les trois langues, RTL, le thème, la navigation, le mobile et les droits agent.

### Intégration continue

`.github/workflows/ci.yml` contient les jobs Java et Docker Compose. Les jobs s’exécuteront lorsque vous pousserez le dépôt sur votre propre GitHub. Leur présence n’implique pas qu’ils ont déjà tourné sur un dépôt distant.

---

## 7. Structure du code

```text
src/main/java/tn/lsi3/goutte/
├── GoutteApplication.java
├── domain/
│   ├── Model.java                  # DTO RMI/JSON
│   ├── WaterService.java           # contrat distant
│   └── InvestigationEngine.java    # invariants, concurrence et enquêtes
├── infra/
│   ├── RuntimeCluster.java         # rôles, broker, RMI, UDP, simulateurs
│   ├── RemoteGateway.java          # client RMI avec reconnexion du stub
│   ├── JmsHub.java                 # lookup JNDI et échanges JMS
│   ├── StateRepository.java        # H2 + outbox transactionnelle
│   ├── SensorSecurity.java         # signature HMAC
│   └── Json.java
└── web/
    ├── SecurityConfig.java
    ├── ApiController.java          # REST, SSE et exports
    └── WeatherService.java
src/main/resources/static/          # frontend sans build Node
src/test/                           # JUnit + intégration
scripts/e2e/                        # Playwright facultatif
.run/                               # configurations IntelliJ partagées
```

### Exécution multiprocessus sans Docker

Après construction du JAR, dans quatre terminaux depuis la racine :

```bash
java -jar target/goutte-enquete-1.0.0.jar --ge.role=broker --ge.data=./data-distributed/broker
java -jar target/goutte-enquete-1.0.0.jar --ge.role=core --ge.data=./data-distributed/core
java -jar target/goutte-enquete-1.0.0.jar --ge.role=web
java -jar target/goutte-enquete-1.0.0.jar --ge.role=simulator
```

Lancer dans cet ordre, attendre le message `ready` de chacun. Les configurations IntelliJ `Distribue 1…4` correspondent à ces rôles. **Arrêter d’abord le mode tout-en-un** pour libérer les ports.

### Variables utiles

| Variable                               | Défaut local            | Rôle                                                            |
| -------------------------------------- | ----------------------- | --------------------------------------------------------------- |
| `PORT`                                 | `8080`                  | HTTP                                                            |
| `GE_ROLE`                              | `all`                   | all / broker / core / web / simulator                           |
| `GE_DATA`                              | `./data`                | Répertoire de données                                           |
| `GE_RMI_HOST`                          | `127.0.0.1`             | Adresse annoncée par le serveur RMI et utilisée par les clients |
| `GE_RMI_PORT`                          | `1099`                  | Registry                                                        |
| `GE_RMI_OBJECT_PORT`                   | `1100`                  | Objet distant                                                   |
| `GE_UDP_HOST`                          | `127.0.0.1`             | Destination UDP du simulateur                                   |
| `GE_UDP_PORT`                          | `9876`                  | Réception UDP                                                   |
| `GE_BROKER_URL`                        | `tcp://127.0.0.1:61616` | Connexion JMS                                                   |
| `GE_BROKER_PORT`                       | `61616`                 | Écoute du broker embarqué                                       |
| `GE_WEATHER`                           | `true`                  | API externe facultative                                         |
| `GE_DEMO_PASSWORD`                     | `Goutte2027!`           | Mot de passe des trois comptes                                  |
| `GE_SERVICE_TOKEN`                     | Voir `.env.example`     | Secret interservices RMI                                        |
| `GE_INGEST_SECRET`                     | Voir `.env.example`     | Secret HMAC des capteurs                                        |
| `GE_BROKER_USER`, `GE_BROKER_PASSWORD` | Voir `.env.example`     | Authentification du broker                                      |

Dans IntelliJ, configurer les variables dans **Run → Edit Configurations → Environment variables**. Le fichier `.env` n’est lu automatiquement que par **Docker Compose**, pas par Spring Boot.

---

## 8. API HTTP

Contrat détaillé : [`src/main/resources/static/openapi.yaml`](src/main/resources/static/openapi.yaml), également accessible sur `/openapi.yaml`.

- `GET /api/auth/csrf` → token et nom du header à réutiliser pour les POST.
- `POST /api/auth/login` → formulaire `username/password`, CSRF requis.
- `GET /api/me`, `/api/snapshot`, `/api/diagnostics`, `/api/weather`.
- `POST /api/commands` → JSON, session et CSRF requis.
- `GET /api/events` → SSE.
- `GET /api/export/audit.csv`, `/api/export/state.json`.
- `POST /api/auth/logout` → CSRF requis.
- `GET /api/health` → liveness publique minimale.

Exemple de commande après authentification :

```json
{
  "requestId": "a623cf64-25c7-43f1-b2cd-d39c4cf1a019",
  "action": "START_TEST",
  "sectorId": "B2"
}
```

Les erreurs métier sont des codes explicites, traduits par le frontend. Les détails internes et secrets ne sont pas renvoyés au navigateur.

---

## 9. Sécurité et limites de déploiement

Ce projet est une **démonstration académique locale**, pas un produit d’exploitation de réseau d’eau.

- Mots de passe de démo connus et communs : les remplacer avant exposition.
- RMI et OpenWire ne sont pas chiffrés par défaut. Réseau de confiance uniquement ; ajouter TLS/VPN et des contrôles réseau en production.
- Les sockets du mode local écoutent par défaut sur les interfaces de la machine. Ne pas ouvrir les ports techniques sur Internet ; utiliser le pare-feu ou Compose (ports techniques non publiés).
- HMAC n’est pas du chiffrement ; un secret de capteur compromis nécessite rotation.
- Un filtre de désérialisation RMI restreint profondeur, volume et classes attendues. Il ne remplace pas l’isolation réseau.
- Les messages JMS transportent du **JSON TextMessage**, pas des objets Java désérialisés.
- Sessions en mémoire, comptes en mémoire, pas de gestion d’utilisateurs ni de MFA.
- Pas de limite de débit applicative globale, de haute disponibilité du cœur, de moteur hydraulique certifié ou de supervision de production.
- Les notifications d’interface et les métriques ne doivent pas être présentées comme une garantie temps réel dur.

---

## 10. Dépannage rapide

| Problème                               | Solution                                                                                            |
| -------------------------------------- | --------------------------------------------------------------------------------------------------- |
| SDK incorrect / version de classe      | Choisir JDK 17+ dans Project SDK **et Maven Runner**.                                               |
| Aucun ▶ / imports rouges               | Ouvrir comme projet Maven, Reload All Maven Projects, attendre la synchronisation.                  |
| Port occupé                            | Arrêter l’ancienne instance ou modifier les ports correspondants. Ne pas mélanger all et distribué. |
| `Address already in use` sur 1099/1100 | Un autre registre/service RMI est déjà actif.                                                       |
| Base verrouillée                       | Ne pas lancer deux cœurs sur le même répertoire `GE_DATA`.                                          |
| Capteurs périmés                       | Reprendre la simulation ; en mode distribué vérifier le simulateur, UDP et l’horloge.               |
| `OBSERVATION_PENDING`                  | Attendre assez de mesures, pas seulement le décompte de l’interface.                                |
| `VERIFICATION_PENDING`                 | Réparer d’abord et attendre trois nouveaux relevés normaux.                                         |
| `SECTOR_LOCKED`                        | Terminer/annuler le test du même bâtiment ou attendre son bail de 90 s.                             |
| Météo indisponible                     | Fonctionnement normal hors ligne ; les enquêtes n’en dépendent pas.                                 |
| Docker ne démarre pas                  | Démarrer Docker Desktop/daemon, vérifier Compose v2 et les ports.                                   |
| Erreur CSRF après une longue session   | Actualiser la page puis se reconnecter.                                                             |
| URL de preview d’un hébergeur          | Configurer HTTPS en frontal et vérifier les cookies/CSRF ; URL frontend toujours relative.          |

## 11. Collaboration et remise

Le dépôt fourni ne contient **aucun faux historique Git ni attribution inventée**. Initialisez votre propre dépôt, travaillez chacun depuis votre compte et documentez les contributions réelles. Les configurations et la CI sont prêtes à être versionnées.

Avant remise : exécuter les tests, répéter la démo, vérifier vos accès GitHub et relire les limites. Le dossier `data/`, les secrets `.env`, les dépendances et `target/` ne doivent pas être commités.

Bibliothèques et polices tierces : voir `THIRD_PARTY_NOTICES.md`.

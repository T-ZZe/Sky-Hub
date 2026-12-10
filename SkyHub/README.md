# SkyHub

> **Le FFA, les kits (`/kit`), les zones protégées (`/claim`) et les PNJ (`/npc`) sont dans le plugin séparé `SkyFFA`** (dossier `SkyFFA/`). SkyHub reste le hub, Hardcore, le monde Event et `/menu`. Le mob FFA du hub ouvre le choix de zone de SkyFFA (installe les deux jars). `/l ffa spawn <zone>` devient `/ffa spawn <zone>`.

Plugin **Paper 1.21.11** (Java 21) : à chaque connexion, le joueur arrive dans un **monde void**, sur une **île flottante enfermée dans une sphère noire**. Trois mobs permettent de rejoindre les différents modes :

| Mob | Nom | Destination par défaut |
|-----|-----|------------------------|
| Wither Squelette (sans épée) | **Hardcore** | monde normal (`world`) |
| Enderman | **Event** | monde vide `Event` (spawn ou dernier checkpoint du joueur) |
| Breeze | **FFA** | monde `ffa` |

Clic droit sur un mob = téléportation.

## Commandes
| Commande | Description | Permission |
|----------|-------------|------------|
| `/hub`, `/lobby`, `/l` | Retour au hub (instantané ici ; dans le FFA, SkyFFA ajoute 5 s sans bouger ; refusé en combat dans le Hardcore) | tout le monde |
| `/l sp hardcore` / `event` / `ffa` | Pose le mob à ta position (il regarde vers le spawn). **L'ancien est supprimé.** | `skyhub.admin` |
| `/event set spawn` | Définit le spawn du monde Event là où tu es | `skyhub.admin` |
| `/event set checkpoint <nom>` | Crée / déplace un checkpoint | `skyhub.admin` |
| `/event delete checkpoint <nom>` | Supprime un checkpoint | `skyhub.admin` |
| `/event list`, `/event tp [spawn\|nom]` | Liste les checkpoints / s'y téléporte | `skyhub.admin` |
| `/l reload` | Recharge la config et recrée les mobs | `skyhub.admin` |

## Permissions
- `skyhub.build` : casser / poser des blocs dans le hub (**modos uniquement**, op par défaut).
- `skyhub.admin` : `/l sp` et `/l reload`.

Exemple avec LuckPerms : `/lp user <pseudo> permission set skyhub.build true`

## Installation
1. `mvn package` (ou jar depuis l'onglet *Actions* de GitHub).
2. Dépose le jar dans `plugins/`.
3. Le monde vide `Event` est créé automatiquement. Crée/importe le monde `ffa` (ex. Multiverse), ou change le nom dans `config.yml`.
4. Au premier lancement, le monde `hub`, l'île et la sphère sont générés.

## Configuration
`plugins/SkyHub/config.yml` : monde, île, sphère (rayon, épaisseur, matériau, lumière), type de mob (`entity`), nom, destination et position de chaque mob, messages (MiniMessage).

## Position sauvegardée
Quand un joueur quitte un monde (Hardcore, Event, FFA) pour le hub (`/hub`, `/l`, ou connexion au serveur), sa position est enregistrée dans `plugins/SkyHub/locations.yml`. En revenant par le mob, il est remis au même endroit. Si le joueur meurt, sa position dans ce monde est oubliée. Désactivable avec `lobby.save-positions: false`.

## Notes
- Pour régénérer le hub, arrête le serveur et supprime le dossier du monde `hub`.
- Les inventaires sont partagés entre les mondes (utilise Multiverse-Inventories pour les séparer).
- Pour un vrai mode Hardcore, le monde de destination doit lui-même être en hardcore.

## Module Hardcore (intégré)
Tout est actif **uniquement dans le monde hardcore** (`hardcore.world` dans `config.yml`, `world_nether` / `world_the_end` inclus).

- Mourir dans le monde hardcore = **banni du monde hardcore** pendant 5 jours réels (`hardcore.ban-hours`). Tu n'es PAS banni du serveur : tu réapparais au hub avec le message de ban et tu peux jouer à l'Event / FFA. Si tu essaies de rejoindre le hardcore (mob, téléportation, connexion), tu es refusé / renvoyé au hub avec le message. Mourir ailleurs ne bannit pas.
- Seule la blacklist (ban définitif) bloque la connexion au serveur.
- Les sanctions (PV, taille, dégâts, reach) ne sont actives que dans le monde hardcore : elles sont retirées au retour au hub / dans un autre monde et réappliquées à l'entrée.
- `/hardcore` (alias `/hardcor`) : menu admin (durée, sanctions, blacklist) — utilisable depuis n'importe quel monde.
- **Fermer le monde Hardcore** : `/hardcore close` (ou `/l close hardcore`) le ferme à **tous les joueurs sauf les OP** (et `hardcore.admin`) : les joueurs qui s'y trouvent sont renvoyés au hub, le mob affiche « Fermé » et toute autre entrée (téléportation, commande) est refusée. `/hardcore open` (ou `/l open hardcore`) le rouvre, `/hardcore status` donne l'état. L'état est sauvegardé (il survit aux redémarrages). Utilisable depuis la console.
- **Primes (`/bounty`, alias `/prime`)** : ouvre la liste des **joueurs connectés** (têtes). **Clic sur une tête** : tout le monde **voit la récompense** posée sur ce joueur ; **une seule personne** (désignée par un admin avec `/bounty setter <pseudo>`) peut **définir la récompense** : elle pose les objets dans le coffre qui s'ouvre, et ce qu'il contient à la fermeture devient la prime (coffre vide = prime retirée). Celui qui **tue** le joueur **dans le monde Hardcore** récupère les objets (annonce dans le chat). `/bounty list` liste les primes, `/bounty remove <pseudo>` (poseur ou admin) retire une prime et rend les objets, `/bounty setter clear` retire le poseur. Données : `hardcore-bounties.yml`.
- `/unban <pseudo>` lève le ban (et retire de la blacklist) ; `/unban all` lève tous les bans temporaires.
- Permissions : `hardcore.admin` (op), `hardcore.bypass` (pas de ban à la mort).
- Données : `plugins/SkyHub/hardcore-data.yml`.

## Ouvrir / fermer des mondes
| Commande | Effet |
|----------|-------|
| `/l open ffa` | Crée (ou recharge) le monde **flat** du mode (nom = `npcs.<mode>.world`) |
| `/l open <nom>` | Pareil avec n'importe quel nom de monde (lettres, chiffres, `_`, `-`) |
| `/l close <ffa\|nom>` | Renvoie les joueurs au hub puis décharge le monde |
| `/l close` ou `/l close all` | Ferme tous les mondes ouverts avec `/l open` |

- Le hub, le monde principal et le monde hardcore ne sont jamais déchargés ; pour fermer l'accès au Hardcore (OP seulement), utilise `/hardcore close`.
- Tant qu'un monde est fermé, cliquer sur son mob affiche « fermé ».
- Les mondes ouverts sont rouverts au redémarrage (`worlds.yml`). Fermer garde le monde sur le disque : le rouvrir retrouve les constructions. Pour repartir de zéro, supprime son dossier serveur éteint.

## Mobs du hub
Chaque mob est agrandi (`scale`), brille dans sa couleur (`glow-color`) et a un gros titre flottant (`title`, `title-scale`) dans `config.yml`.

## Inventaires séparés
Chaque monde garde son équipement et son XP (`inventories.separate` dans `config.yml`). `world`, `world_nether` et `world_the_end` partagent le même inventaire. Les données sont dans `plugins/SkyHub/inventories/<uuid>.yml`. Un monde jamais visité commence avec un inventaire vide.

## Gamerules par monde
`/gamerule <règle> <valeur> [monde]` ne change que le monde où tu te trouves (ou celui indiqué en dernier argument). Les autres mondes gardent leurs valeurs, même après un redémarrage (`gamerules.yml`). Valable pour tous les mondes (Event, ffa, hub...). Désactivable avec `gamerules.per-world: false`. Seule la commande tapée par un joueur est gérée (pas la console).

## Menu de modération `/menu` (ex-EnchantLimit, intégré)
`/menu` (alias `/enchantement`) : limites d'enchantements, pièces d'armure, limites d'objets, cooldowns, PvP / combat tag, équilibrage, PvP / Nether / End. Permission `enchantlimit.admin` (op), `enchantlimit.bypass` pour ignorer les règles.

**Actif uniquement dans le monde Hardcore** (`hardcore.world`, avec son Nether et son End). Partout ailleurs (hub, Event, FFA...), aucune limite, aucun cooldown et aucun combat tag ne s'applique.
- `/menu` édite toujours les réglages du monde Hardcore, d'où que tu sois.
- Quitter le monde Hardcore met fin au combat tag.
- Données : `plugins/SkyHub/limits.yml` (les réglages Hardcore existants sont conservés). Le plugin désactive l'ancien CombatTagPlugin s'il est présent.
- Retire l'ancien `Menu.jar` / `EnchantLimit.jar` des plugins : tout est dans SkyHub.

## /lobby dans le monde Hardcore
- **Interdit en combat** (combat tag du Hardcore, voir `/menu`) : « Impossible de faire /lobby en combat ! ».
- Sinon **5 s sans bouger** (`hardcore.lobby-delay-seconds`, 0 = instantané) : seule la caméra est libre. Bouger, être frappé ou entrer en combat annule le retour au hub.
- Les joueurs avec `enchantlimit.bypass` ne sont pas concernés. Les autres mondes gardent un `/lobby` instantané (le FFA a son propre délai, dans SkyFFA).

## Tab par monde, compteurs, kills invisibles
- **Tab** : chaque joueur ne voit dans la liste que les joueurs de son monde (world, nether et end ensemble ; le FFA, le World FFA, l'Event et le hub chacun à part). Les joueurs restent visibles dans le monde. `tab.per-world: false` désactive ; la permission `skyhub.tab.all` voit tout le monde.
- **Sous chaque mob du hub** : « N joueurs » (mis à jour toutes les 2 s). Mondes comptés : `npcs.<mob>.count-worlds` (le FFA compte `ffa` + `worldffa`). Réglages : `count-enabled`, `count-scale`, `count-offset-y`.
- **Tueur invisible** : si le tueur est invisible (potion ou invisibilité), son pseudo n'apparaît pas dans le message de mort.

## Jump infini (`/jump`, admin)
- `/jump dall` : te donne une **plaque de pression en or**. Pose-la : quiconque marche dessus est téléporté au départ du jump.
- Au départ, **3 blocs apparaissent devant** le joueur et 3 restent derrière ; à chaque nouveau bloc touché, un autre apparaît (jump infini). Les sauts sont toujours faisables (écart de 1 à 2 blocs, dénivelé de -1 à +1). Tomber = fin : le score (blocs franchis) est enregistré et le joueur revient sur la plaque.
- `/jump dall modif start` : le départ du jump = là où tu es (de préférence dans un monde vide, ex. le hub en hauteur ou l'Event). `/jump dall modif blocks [bloc1 ... bloc5]` : pattern de blocs (5 max, répétés dans l'ordre ; sans argument, utilise les blocs de ta barre rapide).
- `/jump record` : pose le **classement des 15 meilleurs scores** (hologramme) là où tu es ; `/jump record remove` le retire.
- Chaque joueur a son propre parcours (décalé de 300 blocs en X) : plusieurs joueurs peuvent jouer en même temps. Casser une plaque jump : admin seulement. Données : `plugins/SkyHub/jump.yml`.

## Réapparition
Quand tu meurs, tu réapparais dans le monde où tu es mort (FFA, Event...) et pas dans le monde principal. Le nether / l'end d'un monde gardent le comportement normal (retour au monde de base).

## Hardcore : couleur et première arrivée
- Le mob et le titre HARDCORE sont en **dark red** (`glow-color: dark_red` dans `config.yml`).
- La **première fois** qu'un joueur entre dans le monde hardcore (via le mob), il apparaît à un endroit sûr tiré au hasard dans un rayon de **250 blocs** autour du spawn du monde (`hardcore.spawn-radius`). Ensuite il retrouve sa dernière position comme d'habitude.

## Monde Event
Monde **totalement vide** (`npcs.event.world`, `Event` par défaut), créé automatiquement. Le mob Enderman du hub y envoie le joueur : au **spawn** de l'Event, ou à son **dernier checkpoint** validé.
- `/event set spawn` : spawn de l'Event (à faire depuis le monde Event). Tant qu'il n'est pas défini, une petite plateforme de pierre 5x5 est posée en `0 64 0` (`event.default-platform`).
- `/event set checkpoint <nom>` / `/event delete checkpoint <nom>` : checkpoints nommés (lettres, chiffres, `_`, `-`).
- Un checkpoint est **validé en passant à côté** (`event.checkpoint-radius`, 2 blocs ; `0` = désactivé). Après une **mort**, ou une **chute dans le vide** (`event.void-rescue`), le joueur revient à son dernier checkpoint validé, sinon au spawn.
- Mode de jeu à l'arrivée : `npcs.event.gamemode` (`ADVENTURE` par défaut). Données dans `plugins/SkyHub/event.yml`.


## Fermer Event et Hardcore (`/l close`)
- `/l close event` (ou `/event close`) : le monde **Event** est fermé à tous sauf les **OP** (et `skyhub.admin`) ; les joueurs qui s'y trouvent repartent au hub, le mob affiche « Fermé ». `/l open event` (ou `/event open`) le rouvre, `/event status` donne l'état (sauvegardé, survit aux redémarrages).
- `/l close hardcore` : idem pour le Hardcore (déjà existant).
- `/l close` ou `/l close all` : ferme **tout** (mondes ouverts avec `/l open` + Hardcore + Event). `/l open all` rouvre Hardcore + Event.

## Arrêt du serveur
À l'arrêt, tous les joueurs hors du hub sont téléportés au spawn du hub (leur position et leur inventaire sont rangés comme d'habitude). Désactivable : `lobby.teleport-on-shutdown: false`.

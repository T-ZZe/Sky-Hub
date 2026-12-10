# SkyFFA

Plugin **Paper 1.21.11** (Java 21), séparé de **SkyHub**. Il contient :
- le **FFA** (5 zones + le **World FFA**, combat de 20 s, `/spawn`, `/lobby` avec délai),
- les **kits** (`/kit`),
- les **zones protégées** (`/claim`),
- les **PNJ personnalisés** (`/npc`).

SkyHub (hub, Hardcore, One Block, `/menu`) est un autre plugin : installe les deux jars dans `plugins/`. SkyFFA fonctionne seul, mais le retour au hub (`/lobby`) et le mob FFA du hub viennent de SkyHub.

## Installation
1. Jars : onglet *Actions* de GitHub (artefacts `SkyHub` et `SkyFFA`).
2. Dépose `SkyHub.jar` et `SkyFFA.jar` dans `plugins/`.
3. Dans `plugins/SkyFFA/config.yml`, `ffa.world` doit avoir le même nom que `npcs.ffa.world` dans `plugins/SkyHub/config.yml` (`ffa` par défaut).
4. **Reprise automatique** : au premier lancement, SkyFFA **copie** depuis `plugins/SkyHub/` les fichiers `kit-data.yml`, `claims.yml`, `claims/`, `custom-npcs.yml`, ainsi que les spawns des zones (`ffa-spawns`) et le nom du monde FFA. Rien n'est supprimé dans SkyHub (tu pourras les effacer ensuite). Un fichier `.migrated-from-skyhub` évite de recommencer.

## Commandes
| Commande | Description | Permission |
|----------|-------------|------------|
| `/spawn` | Dans le FFA : retour au spawn de ta zone (5 s sans bouger, impossible en combat) | tout le monde |
| `/lobby`, `/hub`, `/l` | Dans le FFA : retour au hub après 5 s sans bouger (impossible en combat). Ailleurs, c'est SkyHub | tout le monde |
| `/ffa spawn <zone>` | Définit le spawn de la zone là où tu es (depuis le monde FFA) | `skyhub.admin` |
| `/ffa classement <zone> [kills\|morts\|streak]` | Pose un classement cliquable à ta position (`remove` retire le plus proche) | `skyhub.admin` |
| `/ffa worldkit set\|give\|reset` | Définit le kit du World FFA (copie ton inventaire) / te le donne / revient au kit par défaut | `skyhub.admin` |
| `/ffa worldffa [info\|newzone]` | Infos du World FFA / force le changement de zone | `skyhub.admin` |
| `/ffa reload` | Recharge la config | `skyhub.admin` |
| `/kit`, `/claim`, `/npc` | Voir les sections ci-dessous | voir ci-dessous |

## Permissions
- `skyhub.admin` : (déclarée par SkyHub) commandes admin de SkyFFA.
- `skyhub.spawn` : utiliser `/spawn` (tout le monde par défaut).
- `skyhub.kit.bypass` : ignore le cooldown de 5 min des kits (désactivée par défaut, même pour les OP).
- `skyhub.combat.bypass` : ignore le combat FFA et le délai de 5 s (désactivée par défaut, même pour les OP).

## Kits : cooldown et zones sans kit
- **Cooldown de 5 min par zone** (`kits.cooldown-seconds`) : dès que tu prends ou sauvegardes un kit dans une zone (`/kit set <n>`, `/kit <n>` / `/kit load <n>`, ou les boutons Sauvegarder / Charger de l'éditeur), tu ne peux plus refaire `/kit`, `/kit set`, `/kit <n>` ni `/kit create <zone>` dans **cette zone** pendant 5 minutes. La réapparition équipe toujours automatiquement ton dernier kit. Exemple : tu prends Minecart TNT, tu fais `/kit set 1` : plus de `/kit create cart` ni de `/kit 1` pendant 5 min.
- **Crystal PvP sans kit** (`kits.disabled-zones: [crystal]`) : dans les zones listées, `/kit`, `/kit set`, `/kit <n>`, l'éditeur et le kit automatique à la réapparition sont désactivés. `/kit create crystal` (admin) reste possible pour préparer les objets autorisés. Retire la zone de la liste pour réactiver ses kits.

## Joueur en doré (FFA et World FFA)
Dans chaque zone FFA et dans le World FFA, le joueur avec le **plus de kills depuis sa dernière mort** brille en **doré** (glowing, visible à travers les murs) et la zone est prévenue. Il perd l'effet s'il meurt, s'il est dépassé ou s'il quitte la zone (en cas d'égalité, celui qui brille déjà le reste). Réglages : `ffa.leader-glow`, `ffa.leader-glow-min-kills`.

## Classements FFA (`/ffa classement`)
- `/ffa classement <uhc|mace|crystal|cart|pot|worldffa> [kills|morts|streak]` pose un **hologramme de classement** là où tu es : par défaut les joueurs avec le **plus de kills** de la zone, ou avec `morts` ceux qui ont le **plus de morts**, ou avec `streak` la **win streak** : la plus longue série de kills d'affilée sans mourir sur la période (la série est comptée à l'intérieur de la période choisie). Top 10, mis à jour toutes les minutes.
- **Clique dessus** (clic gauche ou droit) pour changer la période, pour tout le monde : **dernière heure → dernier jour → dernière semaine → dernier mois**. `/ffa classement remove` retire celui qui est à moins de 8 blocs. (`classbord` fonctionne aussi comme nom de commande.)
- Chaque mort dans une zone FFA (ou le World FFA) est enregistrée dans `plugins/SkyFFA/ffa-stats.log` (31 jours conservés). Le kill est attribué au dernier joueur qui t'a frappé ; les morts sans tueur comptent dans « morts ». Les classements sont dans `ffa-boards.yml`.

## World FFA
Bouton **World FFA** dans le menu du mob FFA (en bas, au centre). Un vrai monde (`world-ffa.world`, `worldffa`), créé automatiquement :
- **Apparition aléatoire** (en terre ferme) dans la zone, aussi après une mort.
- **Bordure carrée** de **250x250** ; elle grandit de **250 tous les 5 joueurs** présents dans le monde (5 joueurs = 500x500, 10 = 750x750...). Elle ne rétrécit jamais pendant la vie d'une zone.
- **Toutes les 1h30** (`zone-change-minutes: 90`) la zone **change** : nouveau centre ailleurs dans le monde, taille recalculée, tous les joueurs sont téléportés à un endroit aléatoire de la nouvelle zone. Annonces à 5 min, 1 min, 30 s, 10 s, puis 5 à 1 s ; une barre de boss affiche la taille et le temps restant.
- Le combat de 20 s, l'interdiction de se déconnecter et le `/lobby` avec 5 s sans bouger fonctionnent aussi ici. `/spawn` n'existe pas dans le World FFA (la zone bouge).
- Inventaire séparé automatiquement par SkyHub (le monde a son propre inventaire). Les objets au sol ne disparaissent pas après 180 s ici (règle réservée aux zones FFA).
- **Kit de départ (d'après ta photo)** : armure **en diamant** avec trim (`world-ffa.kit-trim-pattern` / `kit-trim-material`), épée, hache, pioche, bouclier, potions (soin, régénération, vitesse), 3 piles de perles, pommes d'or, toiles, obsidienne, bouteilles d'XP, planches, seau d'eau, torches, tige de brise et **totem en main secondaire** (la masse, la lance et le trident de la photo sont retirés). Donné à l'arrivée (si l'inventaire de ce monde est vide) et à chaque réapparition.
- **Netherite par les kills** : tous les **7 kills sans mourir** (`world-ffa.armor-upgrade-kills`), une pièce passe en netherite, dans l'ordre : **bottes (7), casque (14), jambières (21), plastron (28)**, avec le même trim et les mêmes enchantements. La série retombe à zéro à la mort.
- **Cooldown de 5 min** (`world-ffa.kit-cooldown-seconds`) : après avoir reçu le kit, on ne peut pas le reprendre avant 5 minutes (réapparition sans kit tant que ce n'est pas écoulé) ; ensuite `/kit` dans le World FFA le redonne.
- `/ffa worldkit set` remplace le kit par **ton inventaire** actuel (pour corriger un détail : enchantements, potions...), `/ffa worldkit give` te le donne (sans cooldown), `/ffa worldkit reset` revient au kit par défaut. Stocké dans `worldffa-kit.yml`.
- **Netherite au sol** (`world-ffa.block-netherite-items`) : les objets en netherite ne peuvent pas être ramassés ni jetés dans le World FFA, et ceux d'un joueur qui meurt disparaissent au lieu de tomber.
- **Aucun mob** n'apparaît dans le World FFA ni dans les zones FFA (`world-ffa.block-mob-spawns`, `ffa.block-mob-spawns`) ; les apparitions d'admin (œuf, /summon) restent possibles.
- Admin : `/ffa worldffa info`, `/ffa worldffa newzone` (change la zone tout de suite).
- Le minuteur repart à zéro à chaque redémarrage du serveur (et une nouvelle zone est tirée).

## Configuration
`plugins/SkyFFA/config.yml` : `ffa.world`, `ffa.gamemode`, `ffa.item-despawn-seconds`, `ffa.combat-seconds` (20), `ffa.teleport-delay-seconds` (5), `kits.give-on-respawn`, `claims.*` et tous les messages (MiniMessage).

## FFA : 5 zones (UHC / Mace / Crystal / Cart PvP / Pot)
Cliquer sur le mob FFA du hub (plugin SkyHub) ouvre un menu avec les 5 zones. Elles sont sur **la même map** mais chacune a son **spawn** (il n'y a plus de kits) :
- `/ffa spawn <uhc|mace|crystal|cart|pot>` (admin, depuis le monde FFA) : définit le spawn de la zone là où tu es. Sans spawn défini, la zone utilise le spawn du monde.
- À la mort dans le FFA, tu réapparais au spawn de ta zone.

### Combat FFA, `/spawn` et `/lobby`
- **Combat de 20 s** (`ffa.combat-seconds`) dès que tu frappes un joueur ou que tu es frappé (épée, flèche, cristal, TNT, potion néfaste...). Le temps restant s'affiche dans l'action bar.
- **En combat** : `/spawn`, `/lobby` (`/hub`, `/l`), le changement de zone et `/tp` sont refusés. Perles et chorus restent autorisés.
- **Déconnexion en combat = mort** (un joueur ne peut pas être empêché de quitter, il est donc tué et ses objets tombent). Les autres joueurs du FFA sont prévenus.
- **`/spawn`** (FFA uniquement) : retour au spawn de ta zone. **`/lobby`** dans le FFA : retour au hub. Dans les deux cas **5 s sans bouger** (`ffa.teleport-delay-seconds`) : seule la caméra est libre, bouger ou entrer en combat annule. Hors FFA, `/lobby` reste instantané.
- Dans le monde **Hardcore**, `/lobby` est aussi refusé quand tu es en combat.
- Permission `skyhub.combat.bypass` : ignore tout ça (désactivée par défaut, même pour les OP).

### Kits FFA (`/kit`)
Uniquement dans le FFA, une fois une zone choisie (mob FFA). **3 kits par zone** et par joueur : un kit ne marche que dans sa zone.
- `/kit` : ouvre le **Kit Editor** (3 onglets : Équipement / Utilitaire / Nourriture & potions). Clique sur un objet pour le prendre (shift-clic = direct dans l'inventaire).
- `/kit set <1-3>` : sauvegarde ton inventaire comme kit n. `/kit <1-3>` : équipe le kit n.
- Seuls les objets de la zone sont acceptés (nombre max par pile compris). Au respawn, le dernier kit utilisé est rééquipé (`kits.give-on-respawn`).
- **Objets au sol** : dans le monde FFA, un objet resté au sol plus de 180 s disparaît (`ffa.item-despawn-seconds`, 0 = désactivé).
- Quand tu changes de zone ou que tu quittes le FFA, ton stuff est sauvegardé dans l'ancienne zone et retrouvé en y revenant.
- **Armures** : shift-clic sur une armure = choisir le type, les enchantements ou le trim. Toutes les armures ont Curse of Binding.
- **Shulker** : shift-clic sur une shulker dans ton inventaire = l'ouvrir pour la remplir.
- **Restrictions** : pas de netherite en Mace ni UHC ; Crystal sans élytra, mace ni feu d'artifice.
- **Totems** : UHC aucun, Mace / Cart / Pot 1 maximum, Crystal autant que tu veux.
- **Changement de zone** : ton ancien stuff reste 0,5 s dans l'inventaire (tu peux le jeter), puis il est sauvegardé dans l'ancienne zone et celui de la nouvelle zone est récupéré.
- `/kit create <uhc|mace|crystal|cart|pot>` (admin, `skyhub.admin`) : définir les objets de la zone (mets/retire les objets dans les cases, ferme pour sauvegarder). Données : `kit-data.yml`.

## Zones protégées `/claim` (OP uniquement, sélection en créatif)
1. `/claim wand` (créatif + OP) : clic gauche = position 1, clic droit = position 2 (ou `/claim pos1` / `pos2` là où tu es).
2. `/claim create <nom>` crée la zone. Par défaut tout y est **interdit** pour les joueurs.
3. `/claim flag <nom> <place|break|windcharge|pvp|drop> <allow|deny>` :
   - `place` : poser des blocs ; `windcharge` : utiliser des wind charges ; `pvp` : dégâts entre joueurs (autorisé par défaut) ; `drop` : jeter des objets (autorisé par défaut) ;
   - `break` : casser n'importe quel bloc. Si c'est interdit, un joueur peut quand même casser **les blocs qu'il a posés**. Les blocs d'origine résistent aussi aux explosions.
4. `/claim save <nom>` enregistre les blocs de la zone (c'est l'état de référence).
5. `/claim restore <nom> <durée|off>` : la zone est reconstruite toute seule à cet intervalle (ex : `10m`).
   - Pendant une reconstruction (automatique ou `/claim rebuild`), les **joueurs qui sont dans la zone sont téléportés juste au-dessus** et **tous les cristaux d'Ender de la zone disparaissent**.
6. `/claim expire <nom> <durée|off>` : chaque bloc posé par un joueur disparaît après ce délai (ex : `30s`) et le bloc d'origine revient.
7. `/claim pearl <nom> <durée|off>` : délai entre deux lancers de perle d'Ender dans la zone (ex : `5s`), avec le cooldown visible sur l'objet.
7. `/claim rebuild <nom>` reconstruit tout de suite ; `/claim list`, `/claim info [nom]`, `/claim delete <nom>`.

- Un OP en créatif ignore les règles (pour construire l'arène sans que ses blocs disparaissent).
- Seuls les types de blocs sont sauvegardés : le contenu des coffres, panneaux, etc. n'est pas restauré.
- Sauvegarde et reconstruction se font par paquets (`claims.blocks-per-tick`) pour ne pas lagger. Zone max : `claims.max-volume`.
- Données : `plugins/SkyHub/claims.yml` et `plugins/SkyHub/claims/`.

## PNJ `/npc` (OP)
`/npc <mob> <interface|interaction> <nom> [couleur]` crée un PNJ là où tu es (mob au choix : villager, zombie, breeze...). La couleur du nom est un nom (`red`, `dark_red`, `gold`...) ou un code `#rrggbb` ; le `_` du nom devient un espace.
- **interface** : un clic ouvre une interface de **trade**. Ajoute des échanges avec `/npc trade <nom> add` : l'objet vendu dans la main principale, le prix dans la main secondaire. `/npc trade <nom> clear` les efface (12 max).
- **interaction** : un clic donne un objet ou téléporte.
  - `/npc item <nom> [once]` : l'objet tenu en main est donné à chaque clic (`once` = une seule fois par joueur) ;
  - `/npc teleport <nom>` : un clic téléporte à l'endroit où tu te trouves.
- `/npc mod ffa` pose le **Breeze « Changer de PvP »** : un clic ouvre le choix de la zone (UHC, Mace, Crystal, Cart PvP, Pot) sans repasser par le hub.
- `/npc move <nom>`, `/npc remove <nom>`, `/npc list`.
- Les PNJ sont invincibles, immobiles et sauvegardés dans `plugins/SkyHub/custom-npcs.yml`.


## Nouveau parcours FFA (v1.7)
1. Mob **FFA** du hub → **lobby FFA** (`ffa-lobby.world`, `ffalobby`) : plateforme dans le vide. Inventaire : **boussole** (clic droit = choix du mode : UHC, Mace, Crystal, Cart PvP, Pot, World FFA) et **teinture** (verte = joueurs visibles, grise = tu ne vois que toi). `/kit` sur la plateforme ouvre aussi le choix du mode.
2. L'inventaire du lobby est séparé de celui des zones (SkyHub `inventories.separate: true` obligatoire) : on ne revient jamais au lobby avec du stuff.
3. **Commandes** : dans le lobby, les zones et le World FFA, seules `/kit`, `/spawn`, `/lobby` (`/hub`, `/l`) sont permises (+ `/world` dans le World FFA). Admins (`skyhub.admin`) : tout. Liste : `ffa.allowed-commands`.
4. `/spawn` : spawn de ta zone (5 s). `/lobby` dans une zone ou le World FFA : plateforme du lobby FFA (5 s, impossible en combat). `/lobby` sur la plateforme : retour au hub.

## Kits
- `/kit` dans une zone : **3 livres vierges**. Clic gauche = éditeur existant (bouton **Sauvegarder** dans l'interface), clic droit = équiper. Équiper un kit **remplace** l'ancien inventaire. Seul le kit de ta zone est possible.
- **Kit de départ** : `/kit sp <zone>` (admin) copie ton inventaire (armure et main secondaire comprises) ; `/kit sp <zone> give` l'essaie, `reset` le supprime. Il est donné à la **première arrivée** dans la zone, et à chaque respawn quand le joueur n'a pas de kit (toujours en Crystal, zone sans kit).
- **World FFA** : `/kit` = kit du World FFA (5 min) ; `/kit <uhc|mace|cart|pot>` = kit de départ de ce mode (**3 min** entre deux prises du même kit, `world-ffa.mode-kit-cooldown-seconds`), jamais le Crystal. L'ancien stuff est remplacé.

## Tokens, Ender Chest, shop
- Zones FFA : **1 Token FFA** (étoile du Nether) par kill. Clic droit sur un **Ender Chest** (bloc posé dans la zone) = ton Ender Chest des tokens, **le même dans toutes les zones** (il n'accepte que les tokens ; l'Ender Chest vanilla est désactivé dans le FFA). Les modos proposent des échanges avec `/npc <mob> interface ...` : l'objet de prix en main secondaire = un token (`/ffa token give <joueur> [n] [world]` pour en obtenir un). `/ffa token ec <joueur>` : soldes.
- World FFA : **1 Token World** par kill, dépensé dans `/world shop`. Admin : tiens l'objet, `/world shop add <prix>`, `/world shop remove <n>`, `/world shop list`.
- Anti-farm : tuer le même joueur à la chaîne ne rapporte rien pendant 60 s (`tokens.same-victim-cooldown-seconds`).

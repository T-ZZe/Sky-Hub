# SkyStaff

Plugin **Paper 1.21.11** (Java 21) : mode staff et modération. Permission `skystaff.use` (op par défaut).

## `/staff` (mode staff)
Range ton inventaire (rendu en quittant, avec ta position, ton mode de jeu et ton XP) et te donne **uniquement des objets** :
| Slot | Objet | Effet |
|------|-------|-------|
| 1 | Ender Pearl | Liste de toutes les **têtes** des joueurs connectés (pseudo, monde). Clic gauche = te téléporter, clic droit = voir son inventaire |
| 2 | Bâton de Breeze | Clique (clic droit ou coup) sur le joueur en face de toi : **freeze / dégel** |
| 3 | Papier | Clique sur un joueur : **warn** après une fenêtre de **confirmation** |
| 4 | Teinture | **Vanish** on/off (verte = actif) |
| 9 | Barrier | **Quitte** le mode staff et te rend ton stuff |

En mode staff : vol, invulnérable, pas de construction ni de ramassage, vanish automatique (`auto-vanish`). Si le serveur plante, ton stuff t'est rendu à la reconnexion. Compatible avec les inventaires par monde de SkyHub (le staff garde son stuff d'objets d'un monde à l'autre ; en quittant, retour à la position d'origine).

## Commandes
`/staff [off]`, `/freeze <joueur>`, `/vanish` (`/v`), `/warn <joueur> [raison]`, `/warns <joueur>`, `/clearwarns <joueur>`, `/mute <joueur> [durée|perm] [raison]`, `/unmute`, `/kick <joueur> [raison]`, `/ban <joueur> [durée|perm] [raison]`, `/pardon <joueur>`, `/invsee <joueur>`.
Durées : `30s`, `10m`, `2h`, `7d`, `2w`, `perm`. Un joueur freeze ne peut ni bouger, ni taper de commande, ni casser/poser ; s'il se déconnecte, le staff est prévenu.
Les bans/mutes/warns sont dans `sanctions.yml` (indépendants de la banlist vanilla et du ban Hardcore de SkyHub). Un ban hors ligne exige que le joueur se soit déjà connecté.

## Grades (`/perm`, OP et console uniquement)
`/perm <joueur> <helper|modo|admin|remove>`, `/perm list`, `/perm info <joueur>` (le joueur doit s'être déjà connecté). Les OP et la console ont tous les droits. Stockage : `roles.yml`.
| Grade | Droits |
|-------|--------|
| Helper | `/staff`, téléportation aux joueurs (liste des têtes), `/kick` |
| Modérateur | + `/warn`, `/warns`, `/ban`, `/pardon`, `/mute`, `/unmute`, `/freeze`, `/vanish`, `/invsee` |
| Admin | tout, y compris `/clearwarns` |

L'objet du mode staff n'apparaît que si le grade le permet (Helper : Ender Pearl + Barrier).
**Hiérarchie** : on ne peut kick / ban / mute / warn / freeze qu'un joueur de grade **strictement inférieur** (un Modérateur ne peut donc pas toucher un Admin ni un autre Modérateur). Seul un Admin peut sanctionner un Admin ; seuls les OP peuvent sanctionner un OP. Le staff est prévenu des sanctions (messages `[Staff]`).

**/op, /deop et le mode créatif** : réservés aux vrais OP et à la console. Aucun grade (Helper, Modérateur, Admin) ne les donne ; un garde-fou refuse /op, /deop et tout passage en créatif (/gamemode, /gm, autre plugin) pour tout joueur non-OP, même si un plugin de permissions lui accorde `*`.

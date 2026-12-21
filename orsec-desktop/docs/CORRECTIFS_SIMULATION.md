# Correctifs de simulation — 4 novembre 2026

> Archive historique du prototype PC01–PC07. Ces procédures ne décrivent pas les clients et comptes actuels; leurs anciens lanceurs ont été retirés. Pour le démarrage actuel, voir [`../README.md`](../README.md) et [`../../docs/MODULE_INDEX.md`](../../docs/MODULE_INDEX.md).

## Mise à jour sans perdre la session
Fermer toutes les fenêtres ORSEC sur les sept postes, puis extraire cette archive dans un nouveau dossier et utiliser cette version sur chaque poste. Ne pas lancer les scripts de réinitialisation. Les profils et la session sont conservés dans le dossier utilisateur Windows; le serveur PC07 retrouve ses données à son démarrage. Garder la même machine serveur et le même profil DEMO. Reconnecter manuellement les postes qui étaient en coupure simulée.

## Étapes 4 et 10
La validation affichée vient du serveur avant filtrage des messages par destinataire. PC07 n'a pas à être ajouté aux destinataires des ordres ni des disponibilités. Les messages privés restent privés. Cette correction vaut pour toutes les étapes, y compris les accusés de l'étape 5.

## Saut d'étape
PC07 → Simulation → choisir un numéro dans la nouvelle liste → Aller à cette étape → confirmer.
Exemple : choisir 7 affiche les étapes 1 à 6 comme parcourues. La session et les fiches existantes restent conservées; aucune donnée métier, admission, mission ou décision ORSEC n'est inventée. Si des données nécessaires manquent pour réaliser l'étape choisie, les compléter ou revenir à une étape antérieure. Le saut est journalisé et conservé après redémarrage. La décision de levée reste réservée à PC01. Un poste hors ligne reçoit la nouvelle étape après reconnexion.

## Communications et levée
- Le filtre initial est Toutes accessibles.
- Le détail indique explicitement si un accusé est demandé.
- La revue affiche les PC qui doivent encore accuser réception et l'identifiant de chaque message.
- Le nom PC01 dans le titre de l'ordre désigne son auteur, pas un destinataire en retard.
- L'auteur n'est jamais tenu de s'accuser réception à lui-même, même sur une ancienne liste malformée.
- Un rectificatif avec accusé demandé couvrant les destinataires de l'original remplace l'obligation d'accusé de l'original. Les deux transmissions restent conservées. Deux ordres indépendants restent deux transmissions à accuser.

## Affichage
Les sept badges PC figurent dans la progression; les responsables de l'étape sont mis en évidence. La couleur du texte de navigation est explicite et le contraste des boutons est calculé selon la luminance, notamment sur PC02. La liste des scénarios suit la session au chargement, tout en permettant de choisir un autre scénario avant de le démarrer.

## Carte
Pendant un exercice, Équipe, Ressource, Lieux OSM et Dossiers clôturés sont décochés par défaut. Les données restent disponibles en réactivant les couches. Exercice courant uniquement masque les dossiers hors exercice; les équipes et ressources optées n'apparaissent que si affectées à une mission active. Décocher le périmètre permet de retrouver le référentiel complet. Les filtres portent une pastille de la couleur réelle de chaque type; les états des routes sont expliqués dans la légende.

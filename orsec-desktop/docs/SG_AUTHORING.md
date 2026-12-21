# Guide pratique — rédaction du plan au Secrétariat général

Ce guide décrit le flux présent dans le code, sans présenter les fonctions non livrées du master prompt comme disponibles. L'application reste organisée autour du plan Tichy et des dossiers de révision existants.

## Ouvrir le bureau de rédaction

1. Lancer le client **Secrétariat général** et ouvrir la page **Rédaction du plan**.
2. Choisir une révision dans la barre supérieure. Si aucune n'existe, ouvrir **Révision & versions** puis créer un brouillon à partir de la référence ou d'une version approuvée.
3. Ouvrir **Rédaction des modules**, sélectionner le module à éditer, puis saisir le texte de la section.
4. Utiliser **Contributions**, **Équipes & moyens**, **Dépendances**, **Réunions & PV** et **Vérification** pour consulter les données que le flux actuel relie à la révision.

Les propositions d'aide reprennent certains champs de la contribution sélectionnée; elles ne constituent ni une vérification officielle ni une source indépendante.

## Sauvegarde et reprise locale de la rédaction

Dans un brouillon, le texte de la section est maintenant sauvegardé automatiquement dans un fichier de récupération local après environ 700 ms sans frappe. La limite est de 200 000 caractères par section. Le fichier est séparé par compte, plan et module; les permissions POSIX du fichier et du dossier sont restreintes lorsque le système les prend en charge. Sous Windows, il hérite des ACL du profil utilisateur. La copie n'est **pas chiffrée** et reste sur ce poste : protégez le compte et le disque conformément aux règles de l'installation.

- Le statut **Modifications non enregistrées** indique qu'une sauvegarde locale est en attente.
- **Brouillon local enregistré** signifie seulement que la copie de récupération est sur ce poste. Elle n'est pas encore intégrée au plan et n'a pas été synchronisée.
- La copie de récupération est également enregistrée avant de changer de vue, de quitter le bureau et de fermer l'application.
- En rouvrant le même plan/module avec le même compte, le texte non soumis est restauré. Si le plan a changé depuis la copie, l'écran indique les deux versions et affiche le texte actuellement présent dans la version courante pour comparaison. **Enregistrer la section** demande alors une confirmation explicite avant de réappliquer le texte récupéré à la version courante; aucune fusion automatique n'est faite. Annulez si la comparaison n'est pas terminée.
- Si la sauvegarde locale échoue, le message reste visible et le changement de vue/fermeture est bloqué tant que le texte ne peut pas être conservé. Ne supprimez pas le profil local avant d'avoir récupéré un brouillon nécessaire.

Le bouton **Enregistrer la section** est l'action explicite qui met le texte dans le dossier local du plan via le ClientService. Cette opération est versionnée et peut rester dans la file SQLite en attente de synchronisation; la copie de récupération est normalement supprimée. Si son nettoyage échoue, l'interface le signale et le fichier reste disponible. Le nombre affiché correspond à la file complète de ce module, pas seulement à cette section, et ne constitue pas une confirmation d'acceptation serveur. Consultez **Synchronisation** pour le statut courant. Une erreur de conflit ne doit pas être résolue en remplaçant aveuglément la version du serveur. Comparer les versions dans **Synchronisation** et utiliser le parcours de résolution existant.

## Contrôle, visas et export actuels

- **Documents & diffusion** présente un aperçu textuel et une liste navigable des blocages déterministes connus. Chaque ligne indique une règle, le contrôle qui l'a détectée (pas une citation documentaire), sa cible et l'identifiant/version/empreinte du plan analysé; **Ouvrir l’élément concerné** mène au parcours correspondant. Ces résultats sont recalculés depuis les contrôles existants de complétude, contributions et cohérence. Ils ne sont pas enregistrés comme historique d'analyse, ne portent pas de niveau de risque et ne constituent pas une analyse IA. Zéro blocage détecté ne garantit ni l'exhaustivité ni la conformité du plan.
- **Exporter Word (brouillon)** produit un document explicitement marqué brouillon/non approuvé.
- Le passage à **Prêt pour visa APC**, puis les visas APC/daïra, restent des transitions séparées et validées. Une absence de problème détecté ne vaut pas approbation administrative.
- L'export de ce flux est DOCX. Le PDF, l'aperçu paginé conforme à Word et une gestion générique des annexes ne sont pas documentés comme disponibles ici.

## Limites importantes

Le texte éditorial soumis est stocké dans les champs existants de l'enregistrement plan; cette amélioration n'ajoute pas encore d'historique de révision indépendant pour chaque section. Le service de rédaction locale ne remplace ni la file de synchronisation du plan, ni les contrôles serveur, ni les sauvegardes de l'installation.

L'assistant documentaire répond à des questions sur les documents accessibles et n'analyse pas automatiquement le plan complet. Ne lui transmettez pas manuellement d'information opérationnelle confidentielle sans autorisation. Les corrections et décisions officielles doivent être vérifiées et approuvées par les responsables concernés.

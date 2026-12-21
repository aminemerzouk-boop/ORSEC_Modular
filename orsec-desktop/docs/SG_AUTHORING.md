# Guide pratique — rédaction du plan au Secrétariat général

Ce guide décrit le flux présent dans le code. Le bureau réutilise les dossiers ORSEC, les mesures, les contributions, les services et le circuit de version existants; il ne remplace pas l’application par un éditeur parallèle.

## Ouvrir l’espace de rédaction

1. Lancer le client **Secrétariat général**, ouvrir **Rédaction du plan** et choisir une version.
2. Si nécessaire, créer un brouillon depuis **Révision & versions**, en conservant le circuit existant de référence/version approuvée.
3. Ouvrir **Rédaction des modules**, choisir la mesure/service, puis travailler dans les sections **Présentation et finalité**, **Contexte et périmètre**, **Organisation et coordination**, **Moyens et prérequis**, **Déroulé et consignes** et **Vérification et retour d’expérience**.
4. Utiliser les panneaux de contribution, responsabilités/procédures, moyens et références déclarées pour vérifier ce qui est effectivement présent dans le dossier. Les informations détenues par un service restent à confirmer auprès de ce service; l’éditeur SG n’enregistre pas à sa place une responsabilité ou une contribution.
5. L’aperçu du dossier affiche le plan et le contenu éditorial enregistré. La progression des sections mesure uniquement la présence de texte; elle ne vaut ni contrôle de conformité ni visa.

Une référence déclarée peut être insérée comme texte à vérifier. Si le plan référence le fichier local `ORSEC TICHY 2026.docx` et que le fichier est présent sous le chemin documentaire connu du dépôt, le bouton **Consulter le document source** l’ouvre avec l’application de bureau. Le contenu de ce DOCX n’est pas indexé par l’assistant éditorial et sa présence n’établit pas que chaque référence du plan est à jour ou officielle.

## Brouillon local, enregistrement et synchronisation

La saisie est sauvegardée automatiquement dans un fichier de récupération local après environ 700 ms sans frappe. Le brouillon est isolé par compte, plan et module; il ne modifie pas le plan, n’entre pas dans la file SQLite et n’est pas transmis au serveur. Le texte de récupération reste non chiffré et repose sur les permissions du profil local.

Les champs du plan déjà utilisés par l’application ont des limites de taille. Pour les respecter, la présentation est limitée à 16 000 caractères et les autres sections d’un module sont regroupées dans un champ JSON plafonné à 15 000 caractères. Les sections existantes et les anciens champs de présentation (y compris les clés numériques historiques) restent lisibles. Lors d’un enregistrement explicite, les anciens champs de sections sont compactés sans migration de schéma ni modification du format `Domain.Record`/Codec.

- **Modifications locales en attente de sauvegarde…** indique qu’une sauvegarde de récupération est prévue.
- **Brouillon local enregistré** signifie uniquement que la copie locale est conservée; elle n’est pas intégrée au plan et n’est pas synchronisée.
- Le brouillon est récupéré lors de la réouverture du même compte/plan/module. S’il vient d’une autre version, l’écran affiche la version d’origine et le texte actuellement enregistré. L’application ne fusionne pas automatiquement les versions.
- Si l’écriture locale échoue, l’état reste visible et la navigation/fermeture ne doit pas abandonner le texte non sauvegardé.
- **Enregistrer la rédaction dans la version de travail** est l’action explicite qui écrit les sections dans l’enregistrement plan existant, via `ClientService` et les contrôles version/permission de `ServerEngine`. Le statut en haut du bureau et la file du client indiquent l’état de synchronisation; un enregistrement local n’est pas une confirmation serveur. Les conflits restent soumis au parcours de comparaison/résolution existant.

Le texte éditorial utilise les champs existants du plan; il n’introduit pas une entité de révision indépendante pour chaque section. Le brouillon de récupération, les annotations de revue et l’historique du laboratoire sont séparés de ces champs et du flux de synchronisation.

## Contrôles déterministes et analyse IA

**Documents & revue** garde les contrôles déterministes de préparation du dossier. Les blocages affichent leur règle, leur détecteur, leur cible, la version et l’empreinte de contenu; ils sont recalculés depuis les données existantes. Des contrôles éditoriaux reproductibles signalent également certains marqueurs explicites « à confirmer » et l’égalité littérale titulaire/suppléant. Ils ne constituent pas une règle juridique générale. L’absence de constat n’atteste ni l’exhaustivité ni la conformité du plan.

Le bouton **Analyser le plan entier avec le modèle local** transmet un snapshot structuré du plan, de ses mesures/modules, des contributions présentes et des sections éditoriales à l’API IA locale. `EditorialAiClient` appelle `/api/editorial/analyze` directement, sans `/api/ask`, retrieval documentaire, lecture Qdrant ni écriture RAG. La configuration existante limite l’hôte à la boucle locale et les redirections HTTP ne sont pas suivies. Le modèle doit être disponible; en cas d’échec, aucun constat simulé ou résultat de remplacement n’est enregistré. L’API refuse un snapshot supérieur à 160 Kio pour préserver ses limites de requête; les écrans de plan restent consultables et l’enregistrement explicite des champs n’est pas affecté par ce plafond IA distinct.

Chaque constat IA est rattaché à un emplacement du snapshot et affiche catégorie, gravité proposée, éléments factuels référencés, correction suggérée, confiance auto-déclarée (non calibrée), incertitude et état de revue. Les contrôles locaux déterministes et les résultats IA sont clairement distingués.

- **Accepter**, **Rejeter**, **Modifier la correction** et **Marquer comme traité** enregistrent une revue humaine locale; ces actions seules ne modifient pas le plan.
- **Ouvrir l’emplacement** navigue vers la section ou le parcours concerné. Les champs de responsabilité/contribution qui appartiennent au module ne sont pas insérés par l’éditeur SG.
- Une correction peut être insérée dans une section éditoriale admissible uniquement comme brouillon local. Une sauvegarde explicite et les contrôles habituels restent requis avant toute écriture au plan.
- Les analyses sont liées à l’empreinte du snapshot. Une nouvelle analyse est nécessaire après modification. Les états de revue et corrections humaines sont conservés séparément; une analyse IA n’est jamais un visa ou une approbation administrative.

L’aide **Demander une proposition au modèle local** est ancrée dans les données du plan transmises et dans la section cible. Elle indique les faits référencés, les informations manquantes et l’incertitude. Elle n’invente pas de source et ne complète pas les données opérationnelles absentes. La proposition doit être relue, insérée explicitement dans le brouillon, puis enregistrée séparément.

## Laboratoire d’évaluation isolé

Le **Laboratoire IA · copies isolées** n’accepte la création d’une copie que lorsque le plan sélectionné porte explicitement `template=Oui` ou `trainingOrigin=Oui`; la vérification est faite dans l’interface et dans la méthode de création. La copie est un snapshot JSON dans l’espace local de laboratoire. Aucun enregistrement `ClientService`, opération de plan, élément de file de synchronisation ou écriture RAG n’est émis.

Des défauts contrôlés (contact/procédure/source retirés, ou titulaire rendu identique au suppléant) ne sont proposés que si la donnée existe dans la copie. Les erreurs attendues sont étiquetées avant l’appel au modèle. Le laboratoire appelle le même endpoint d’analyse locale réel; il ne fabrique jamais d’observations si le modèle est indisponible. Il enregistre localement les observations, le modèle/méthode, les empreintes du snapshot et du jeu d’étiquettes, ainsi que TP/FP/FN, précision, rappel, exactitude de localisation et de classification et indicateurs de couverture des corrections. Dès que l’une des empreintes diffère de la copie ou du jeu d’étiquettes courant, les métriques concernées sont marquées **obsolètes**. La couverture lexicale est un proxy, pas une évaluation sémantique complète. Les deltas sont affichés uniquement lorsque le snapshot et les étiquettes des deux exécutions correspondent.

Le laboratoire conserve au plus 16 copies et 10 exécutions par copie dans son historique local privé. Il ne remplace pas une campagne d’évaluation statistique, un jeu de vérité terrain validé par des spécialistes, ou une vérification du modèle en production.

## Word, visas et limites

L’export DOCX reprend le contenu du plan sélectionné, ses sections éditoriales enregistrées, ses mesures/responsabilités et le contenu de concertation disponible. Il affiche l’identité/version/état du dossier, les mentions du circuit administratif, un avertissement explicite pour le brouillon et une empreinte du contenu contrôlé; des styles, en-têtes, pieds de page et relations OOXML sont inclus. L’analyse IA n’est ni exportée comme visa ni présentée comme approbation. Le PDF et l’aperçu paginé fidèle au rendu Word ne sont pas implémentés dans ce flux.

Le plan conserve son circuit existant **Prêt pour visa APC → visa APC → visa de la daïra**. Les règles de préparation restent distinctes de l’IA. Les propositions éditoriales et les constats ne changent pas ce circuit.

**Limites vérifiées du périmètre :** la persistance opérationnelle du texte utilise les champs `Record` existants; PostgreSQL et une vraie synchronisation multi-postes n’ont pas été testés dans cette session. Les historiques IA/laboratoire sont locaux à ce profil, non chiffrés et non synchronisés. Ollama/Qdrant et les parcours JavaFX ne sont pas attestés par les tests hors ligne disponibles. Le PDF, la gestion de révisions indépendante par section et l’extraction automatique de texte du DOCX source ne sont pas fournis.

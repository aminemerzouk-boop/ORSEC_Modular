# Exemples de scénarios pour l’IA locale

Ce dossier contient dix scénarios de simulation **entièrement fictifs** au format JSON version 1. Ils sont conservés comme fichiers ordinaires : aucune donnée du scénario guidé Tichy, aucun dossier ORSEC et aucune donnée opérationnelle n’y sont utilisés.

Dans **Assistant IA → Simulation**, cliquez sur **Préparer l’IA avec des exemples**. L’application relit les fichiers `.json` présents directement dans ce dossier, les valide avec le même `SimulationScenario` que l’importateur, puis n’utilise que les fichiers valides comme contexte des prochaines générations. Les JSON ajoutés à ce dossier sont donc découverts à la prochaine préparation. Un fichier invalide est ignoré et signalé; les versions valides ne sont jamais modifiées.

La préparation n’entraîne pas le modèle : elle n’altère ni poids du modèle ni index RAG. Le backend local reçoit les exemples de scénario comme contexte de génération, en plus de la demande et du modèle de départ. Il en extrait des résumés structurels pour limiter la taille du prompt. Les réponses générées restent des brouillons non vérifiés jusqu’à leur validation stricte dans l’application.

Contraintes appliquées : scénario DEMO version 1, maximum 48 Kio par fichier, 24 exemples et 512 Kio cumulés par préparation. Fichiers `.json` supplémentaires au-delà des limites sont ignorés et signalés. Le dossier par défaut est `orsec-desktop/scenario-examples` depuis le dépôt; les lanceurs de l’application se placent dans `orsec-desktop`. Pour un autre emplacement, définir la propriété Java `-Dorsec.scenario.examples.dir=/chemin/du/dossier`.

Chaque exemple doit respecter le schéma et les règles de [`SimulationScenario`](../core/src/main/features/simulation/java/dz/orsec/core/SimulationScenario.java). Utilisez des identifiants uniques et des lieux, organisations, nombres et événements fictifs. Ces fichiers servent uniquement à l’inspiration d’exercices et ne sont pas des procédures opérationnelles.

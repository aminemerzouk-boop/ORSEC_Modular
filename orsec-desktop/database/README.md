# Base intégrée

Commencer par ../docs/DATABASE_INTEGRATION.md.

Les fichiers ORSEC_Tichy_Sprint6_PostgreSQL.sql et ORSEC_Tichy_Sprint6_Smoke_Tests.sql sont des copies corrigées des fichiers fournis. Le correctif compatibility.sql traite les contraintes facultatives lorsqu’une copie plus ancienne du schéma existe déjà.

Le lanceur SEED-POSTGRES-WINDOWS.bat charge les données fictives de présentation par le même modèle Java que l’application. Les tables métier et les dossiers du protocole sont enregistrés dans une transaction. EXAMPLES_READ_ONLY.sql permet de montrer les équipes, victimes, ressources et affectations après le chargement.

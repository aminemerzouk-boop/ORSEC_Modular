# Déploiement documentaire — état et protections restantes

## État de ce jalon

L'intégration locale JavaFX → FastAPI est implémentée. Le client refuse les hôtes distants et les redirections HTTP. Le port API publié par Compose est 127.0.0.1:8001 par défaut (variable ORSEC_API_PORT, port interne 8000); Ollama reste sur 127.0.0.1:11434 et Qdrant sur 127.0.0.1:6333. Le bind interne 0.0.0.0 d'un conteneur n'est pas une autorisation de publier le service sur le LAN.

Un client de module qui exécute Java et le backend RAG local peut utiliser l'assistant sur la même machine. La configuration livrée n'autorise pas les autres clients de module à se connecter à une API RAG distante. Le service ORSEC partagé reste indépendant, sur ses propres ports et protocoles; il n'est pas un proxy pour le RAG.

## Vérifier la capacité de la machine locale

Le matériel disponible n'a pas été mesuré dans cet environnement. Avant de choisir une machine pour exécuter ORSEC et les services RAG locaux, relever la RAM disponible pendant l'utilisation du client ORSEC, CPU, espace disque, tailles exactes des modèles/volumes et temps de réponse représentatifs. Tester la concurrence et l'effet de l'inférence sur les écritures/synchronisations opérationnelles. Conserver les réglages existants de contexte et de parallélisme pendant ces mesures. Aucun changement de modèle ou promesse de capacité n'est inclus dans ce jalon.

## Protections requises avant accès multi-postes

| Protection | Travail restant |
|---|---|
| Authentification | Identifier chaque utilisateur/poste avec un mécanisme vérifié, par exemple une passerelle avec identité nominative et/ou certificats clients. Le backend de développement actuel n'en fournit aucune. |
| Autorisation | Vérifier les droits d'accès aux documents et à chaque demande côté service. Le simple choix d'un rôle dans l'interface n'établit pas une identité fiable. |
| Chiffrement | TLS avec validation correcte des certificats, ou transport authentifié et chiffré ayant fait l'objet de tests équivalents. Aucun mode trust-all ne doit être ajouté. |
| Réseau | Pare-feu limité aux postes autorisés; aucune publication directe d'Ollama ou Qdrant. Seule une API protégée doit être accessible. |
| Secrets | Stockage adapté, rotation/révocation; jamais de secret dans l'URL ou les journaux de questions/réponses. |
| Disponibilité | Limites de concurrence, débit, taille et durée; comportement clair quand le backend local ou un modèle est occupé ou hors ligne. |
| Traçabilité | Événements minimaux d'accès/erreur avec politique de conservation et protection des données; éviter de journaliser intégralement les documents ou questions. |
| Validation documentaire | Provenance réelle, version des documents, revue humaine et contrôle des instructions malveillantes présentes dans les passages. Le dossier approved n'est pas une approbation. |

La clé LAN partagée et les en-têtes de rôle du prototype Java ne sont pas réutilisés comme authentification du RAG. Réutiliser cette identité ne serait acceptable qu'après une conception et des tests démontrant sa sécurité. La documentation constitue ici une exigence de déploiement, pas une protection déjà opérationnelle.

## Étapes de validation futures

1. Mesurer le matériel et restaurer les données/modèles existants sans modification de collection ou réindexation automatique.
2. Mettre en place et tester la passerelle, les identités, autorisations, certificats et règles réseau sur un environnement de test.
3. Tester positivement et négativement les accès de chaque poste, les certificats invalides, utilisateurs non autorisés, quotas, délais et pannes.
4. Adapter explicitement le validateur d'URL Java uniquement lorsque l'API distante est authentifiée et chiffrée; ajouter les tests de sécurité correspondants.
5. Effectuer les tests réels sur les clients de module concernés et vérifier qu'aucune question documentaire ne peut modifier les dossiers opérationnels.

**Accès LAN non activé et non validé dans cette livraison.** Aucun service, tunnel ou proxy distant n'a été créé. Les données vectorielles et opérationnelles restent séparées. L'application continue à fonctionner si le service documentaire disparaît.

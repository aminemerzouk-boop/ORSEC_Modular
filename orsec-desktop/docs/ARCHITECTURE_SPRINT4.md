# Architecture Sprint 4

Le socle JavaFX et le protocole binaire explicite de version 2 sont conservés. Les nouveaux dossiers RECEIPT, EXERCISE et EXERCISE_ACK utilisent le même stockage de champs bornés. ServerEngine reste l'autorité transactionnelle pour les droits, versions, capacités, réservations et décisions; l'interface ne décide pas seule de la validité d'une étape.

Exercise contient trois configurations prédéfinies et seize étapes. L'état central persiste run, scénario, numéro d'étape et statut. L'API /api/exercise est réservée au rôle PC07, vérifie l'identifiant de session et les conditions métier pour avancer. Les contrôles pause/reprise/arrêt sont globaux. Un démarrage archive l'état précédent et crée une session fictive fraîche dans le profil DEMO uniquement.

ClientService lit d'abord la session puis choisit le cache SQLite correspondant avant d'envoyer les opérations. Les anciens caches restent en place. Un pointeur local retrouve le dernier cache et un marqueur conserve la coupure au redémarrage. X-ORSEC-RUN protège l'API d'écriture contre une ancienne session. L'isolement de PC02/PC05 est appliqué côté client après réception des consignes de coupure; reconnexion explicite pour poursuivre.

Communications conserve les messages originaux; réponses, rectificatifs, transferts, relances et signalements au commandement portent un lien source. Les accusés sont des records append-only dont l'identité est déterminée par message, destinataire et étape. La réception par l'application est automatique après stockage du snapshot; l'ouverture et l'accusé sont des actions distinctes. Les non-destinataires ne reçoivent pas les corps de messages dans les snapshots, sauf PC1 qui supervise. Les rôles restent déclaratifs avec une clé d'exercice : pas de gestion des utilisateurs complète.

OrsecReview bloque la levée/clôture selon les missions, alertes, voies, orientations et accusés attendus. La levée demande une décision PC1 complète et un relais des personnes hébergées. Les missions terminées ne ferment pas l'événement et n'archivent pas le plan préparé.

Discovery utilise des datagrammes bornés, un jeton de corrélation et les adresses de broadcast des interfaces actives. Réponse unicast sur le LAN actuel, port UDP4179. L'IP source alimente le sélecteur de connexion HTTP4178; l'adresse manuelle est un secours. La découverte n'authentifie pas un serveur et ne configure pas le Wi-Fi.

Appearance stocke des propriétés et une feuille CSS dérivée par rôle sur la machine. Les fenêtres héritent du thème de leur propriétaire. Les paramètres ne font pas partie des dossiers opérationnels synchronisés. RgbTimeCrypt chiffre facultativement le corps d'une transmission avant sa mise en file; voir CHIFFREMENT_SAMOU.md pour la portée exacte.

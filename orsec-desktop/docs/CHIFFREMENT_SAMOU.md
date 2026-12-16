# RGB-TimeCrypt — intégration de la contribution de Samou MEGHARBA

## Ce qui est repris

La source fournie code.7z contient rgb_timecrypt.py (auteur indiqué : Samou MEGHARBA), backend_orsec_core.py, un pont Python REST et un client Java. La source originale est conservée sous references/samou/code.7z et rgb_timecrypt.py pour attribution et comparaison. Elle n'est pas exécutée par les lanceurs de l'application.

RgbTimeCrypt.java reprend en Java la dérivation HKDF-SHA256 (extraction HMAC puis expansion) avec nonce aléatoire de 16 octets, les informations chiffrement||timestamp et flag||timestamp, AES-256-GCM avec IV de 12 octets et tag de 128 bits, et le repère RGB de quatre octets dérivés. Les primitives sont fournies par la JCA du JDK, sans réimplémenter AES. Un vecteur indépendant Python HKDF/AES-GCM est vérifié dans Sprint4IntegrationTest.

## Adaptation nécessaire au hors ligne

Le prototype Python cherche un timestamp caché dans une fenêtre temporelle, par défaut ±2 secondes. Un message retardé de plusieurs minutes ou heures échouerait. La variante RGB1 de l'application transporte l'horodatage dans l'enveloppe et l'authentifie avec GCM. L'identifiant du message, l'auteur et la liste canonique des destinataires sont également liés au tag par les données associées (AAD). Le nonce est généré par SecureRandom. Les paquets ne sont donc pas directement interchangeables avec la méthode decrypt temporelle originale : c'est une adaptation documentée pour l'archivage et la livraison différée.

Un nonce aléatoire évite la réutilisation de paramètres; il ne suffit pas à lui seul à empêcher un rejeu. Le serveur utilise les identifiants d'opération, les versions de dossiers et l'identifiant de session pour refuser doublons et opérations d'anciens exercices. La chaîne SHA-256 du journal préexistante reste un contrôle d'intégrité local; aucune blockchain décentralisée signée n'est ajoutée.

## Où l'utiliser

1. Sur un poste : Paramètres → Générer une clé de chiffrement → Copier la clé → Appliquer.
2. Partager cette clé par un moyen approprié avec les seuls destinataires prévus; saisir et enregistrer la même clé dans leurs paramètres locaux.
3. Communications → Nouvelle transmission → cocher Chiffrer le corps.
4. Le corps est scellé avant l'écriture dans la file SQLite; le serveur conserve le paquet, sans recevoir la clé.
5. Le destinataire ouvre le message : sa clé locale déchiffre et vérifie le tag; une mauvaise clé ou un paquet modifié est refusé. Le repère RGB n'est qu'une représentation visuelle.

## Limites explicites

La clé d'exercice commune autorise l'accès au serveur; elle est distincte de la clé AES générée. Les métadonnées, titres, rapports de mission et autres données opérationnelles ne sont pas chiffrés par cette option. Le transport reste HTTP : TLS, certificats et authentification nominative restent à développer. La clé AES se trouve dans les préférences locales, protégées par les permissions du système, pas dans un coffre cryptographique. Une rotation exige de conserver les anciennes clés pour relire l'historique; aucun service de gestion de clés n'est ajouté. Ne pas présenter cette intégration comme une certification ou une sécurité de production.

Le pont Python original, ses acteurs codés en dur et son secret de démonstration ne sont pas démarrés. Les intégrer tels quels aurait dupliqué le serveur et introduit une seconde autorité métier. Les primitives cryptographiques utiles sont reprises dans le parcours Java existant, avec attribution.

## Références techniques

- Contribution de Samou MEGHARBA : references/samou/rgb_timecrypt.py.
- Java Cryptography Architecture : https://docs.oracle.com/en/java/javase/17/security/java-cryptography-architecture-jca-reference-guide.html
- HKDF : RFC 5869, https://www.rfc-editor.org/rfc/rfc5869
- AES-GCM : NIST SP 800-38D, https://csrc.nist.gov/pubs/sp/800/38/d/final

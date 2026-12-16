# Validation de la livraison Sprint 4.0

Vérification finale le 4 novembre 2026. **598 assertions réussies dans sept suites.** Ce total inclut les contrôles de champs et de disposition; il ne correspond pas à 598 scénarios métier distincts.

| Suite | Assertions | Périmètre |
|---|---:|---|
| Sprint4IntegrationTest | 314 | Trois scénarios complets, HTTP, SQLite, arrivée tardive, coupure, reprise, isolation des sessions et redémarrage serveur. |
| Sprint4UiTest | 17 | Écrans JavaFX, paramètres, accusé réel, composition chiffrée et lecture par le destinataire. |
| Sprint4RulesTest | 19 | Droits des transmissions, intégrité du chiffrement, décision de levée conservée, pause/reprise/arrêt. |
| CoreSmokeTest | 72 | Réservations, capacités, transitions, droits, HTTP, cache et conflits. |
| WorkspaceFlowTest | 54 | Orientations, admissions, voies, suggestions et rapports successifs sauvegardés hors ligne. |
| MapIntegrationTest | 21 | Géométries OSM, positions, restrictions routières et persistance. |
| FireFormLayoutTest | 101 | Quatorze fiches de création dans un seul onglet à 1366×768, préremplissage et boutons fixes. |

## Résultats observés

Incendie, Inondation et Séisme parcourent chacun seize étapes validées par le serveur. Les postes santé/hébergement peuvent rejoindre après le début; l'étape courante est récupérée. PC02 et PC05 conservent leurs opérations pendant la coupure et reprennent sans doublon. Une session nouvelle ne rejoue pas l'ancienne file, qui reste dans son ancien cache. Le serveur refuse les écritures d'un ancien run. Le cache, l'état hors ligne et la session sont retrouvés au redémarrage. Les états centraux précédents sont archivés.

La fin de mission PC02 laisse l'événement actif et les autres organismes poursuivent leur travail. Les missions actives, restrictions, orientations nécessaires et accusés manquants sont contrôlés pour la levée. PC1 doit consigner une décision et un relais d'hébergement; la clôture ne vide pas les centres. Une décision de levée enregistrée ne peut pas être réécrite silencieusement. Les corps de transmissions envoyées restent conservés; les destinataires créent leurs propres accusés.

Le test graphique compose et transmet un corps chiffré depuis PC03 puis le lit sur PC01 avec la même clé locale. Un vecteur indépendant Python vérifie l'adaptation HKDF/AES-GCM; mauvaise clé, substitution de contexte et altération du tag sont rejetées. Dix captures de scènes réellement exécutées illustrent DEMARRER_ICI.html.

## Environnement et portée

Sources principales compilées par Eclipse ECJ, cible Java17, API JavaFX Windows21.0.2 embarquées. Tests exécutés sur Java17 Linux, JavaFX21.0.2 et rendu logiciel/Monocle17.0.10; découverte UDP testée localement, opérations échangées par de vrais clients HTTP et caches SQLite. Les avertissements d'initialisation graphique/fallback logiciel dans certains journaux ne constituent pas des échecs des assertions.

Les scripts PowerShell/Windows ont été relus mais n'ont pas été exécutés nativement ici. Le Wi-Fi physique, le pare-feu Windows et les écrans réels de présentation restent à vérifier. Les tests de formulaires inspectent les fiches dans un écran simulé1366×768; un fort agrandissement conserve un défilement de secours. Les tests et leurs données sont isolés dans des répertoires temporaires.

## Rejouer

RUN-SPRINT4-TESTS.bat utilise le JDK détecté, compile les tests et lance les suites essentielles. Fermer les instances ORSEC utilisant TCP4178 et UDP4179 auparavant. BUILD-OFFLINE-WINDOWS.bat recompile l'application. Les tests Java et leurs journaux complets sont livrés. La suite de formulaires est disponible via RUN-UX-TESTS.bat/CompactLayoutTest.

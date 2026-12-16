# Validation des correctifs — 4 novembre 2026

533 assertions réussies dans huit suites. Tests exécutés sous Java17/Linux et JavaFX/Monocle, rendu logiciel 1366×768. Les scripts Windows et un véritable réseau Wi-Fi Windows ne sont pas exécutés ici.

- SimulationFixTest : 27 assertions.
- SimulationFixUiTest : 9 assertions.
- Sprint4IntegrationTest : 314 assertions.
- Sprint4UiTest : 17 assertions.
- Sprint4RulesTest : 19 assertions.
- CoreSmokeTest : 72 assertions.
- WorkspaceFlowTest : 54 assertions.
- MapIntegrationTest : 21 assertions.

Les tests reproduisent le blocage à l’étape4, vérifient la condition serveur de l’étape10 sans divulguer les messages, les sauts HTTP réservés à PC07, la persistance des sauts, le contraste PC02, le filtre initial des transmissions, les badges des sept postes, le périmètre cartographique et les accusés des rectificatifs. Les trois scénarios passent chacun les seize étapes avec coupure, reprise et décision de levée PC01.

Les sauts modifient le parcours pédagogique sans fabriquer de données métier : les contrôles de mission, capacité et levée restent applicables.

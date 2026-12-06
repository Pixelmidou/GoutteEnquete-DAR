# Composants tiers

Les composants sont déclarés dans `pom.xml` et leurs versions transitives sont résolues par Maven. Le code applicatif est celui du projet académique GoutteEnquête ; aucune licence de logiciel tiers n'est transférée au code propre du projet.

- Spring Boot / Spring Framework / Spring Security : Apache License 2.0.
- Apache ActiveMQ et Maven Wrapper : Apache License 2.0. Les scripts Wrapper conservent leurs en-têtes d'origine.
- Jackson : Apache License 2.0.
- H2 : double licence MPL 2.0 / EPL 1.0 (voir distribution H2).
- JUnit : EPL 2.0 ; Mockito : MIT ; Awaitility : Apache 2.0.
- Playwright (tests facultatifs) : Apache License 2.0.
- Police Geist : SIL Open Font License 1.1 ; texte dans `src/main/resources/static/fonts/Geist-OFL.txt`.
- Police Noto Sans Arabic : SIL Open Font License 1.1 ; texte dans `src/main/resources/static/fonts/NotoArabic-OFL.txt`.
- Icônes : petits tracés SVG embarqués de style générique (aucune dépendance distante).
- Données météo : Open-Meteo, https://open-meteo.com/. Attribution dans l'application. Vérifier les conditions d'utilisation du fournisseur avant un déploiement commercial.
- Images Docker : Maven et Eclipse Temurin, soumises aux licences de leurs distributions respectives. Elles ne sont pas redistribuées dans l'archive source.

Les fichiers de cours de l'enseignante ne sont pas redistribués dans ce dépôt.

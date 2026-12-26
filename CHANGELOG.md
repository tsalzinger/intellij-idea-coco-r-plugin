# Coco/R Plugin for IntelliJ IDEA Changelog

## [Unreleased]
### Compatibility
- Require IntelliJ IDEA 2026.3 or later

### Changed
- Run Coco/R in the background, without blocking the IDE
- Show the explanation of the Java injection mode when opening the settings page
- Update to the current version of Coco/R

### Fixed
- Don't generate a scanner and parser for grammars with errors
- Don't keep closed projects in memory after running Coco/R

### Development
- Migrate to the IntelliJ Platform Gradle Plugin 2.x, Gradle 9, and Kotlin 2.4
- Test editor features and running Coco/R within an IDE environment

## [1.5.0]
### Compatibility
- Ensure compatibility with 2020.3

### Development
- Adapt build to be based on [IntelliJ Platform Plugin Template](https://github.com/JetBrains/intellij-platform-plugin-template)
- Update gradle wrapper to 6.8
- Update kotlin to 1.4.21
- Introduce ktlint and detekt
- Utilize GitHub Actions for build/release
- Update to java 11

### Fixed
- Correctly handle EOF in within 'arbitrary code' sections (applied from v1.2.1/v1.3.1/v1.4.1 - it wasn't applied on the main branch before)

## [1.4.1]
### Fixed
- Correctly handle EOF in within 'arbitrary code' sections (applied from v1.2.1/v1.3.1)


## [1.4.0]
### Changed
- Development - Replaced all references from 'Scheinecker' to 'Salzinger' (except plugin id)

### Fixed
- Compatibility with 2020.1 EAP
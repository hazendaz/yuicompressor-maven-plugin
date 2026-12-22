# Copilot instructions

- Target Java 17 and follow the existing package structure and style.
- Add the repository's LGPL-2.1-or-later SPDX header to new Java files.
- Use JUnit Jupiter and `@TempDir` for isolated tests.
- For Maven goal configuration and end-to-end behavior, prefer the plugin testing harness with `@MojoTest`, `@InjectMojo`, and `MojoExtension`. Use direct construction and mocks for focused unit cases the harness cannot cover.
- Assert observable behavior such as generated files, contents, and expected Maven exceptions. Keep test data in temporary directories.
- Run `./mvnw test` after Java or test changes. Run `./mvnw verify` when packaging or Maven Invoker integration behavior changes. On Windows, use `./mvnw.cmd`.
- Do not edit generated `HelpMojo` output under `target`; update its Maven Plugin Tools inputs instead.
- Preserve the JaCoCo minimum configured in `pom.xml`; improve coverage by testing behavior.

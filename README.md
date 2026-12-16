# Android Flow Lens

Android Flow Lens é um plugin Gradle para **revisão de segurança de aplicativos Android compiláveis**. Ele lê o bytecode Java/Kotlin de uma variante antes da otimização do aplicativo pelo R8, produz um inventário de métodos/chamadas/fluxo de controle e procura fluxos de dados configurados dentro de cada método. O plugin **não modifica o APK/AAB**, não executa o aplicativo e não reconstrói código-fonte original.

O resultado é evidência para investigação, não uma lista de vulnerabilidades confirmadas. O objetivo do `llm.md` é oferecer um contexto pequeno para revisão humana ou com LLM; o relatório completo permanece disponível para aprofundamento. Consulte [ARCHITECTURE.md](ARCHITECTURE.md) para o modelo de análise e suas aproximações.

## Estado atual

- **`core/`**: analisador de bytecode ASM e CLI independente. Registra classes, métodos, chamadas declaradas, fluxo de controle local e achados de taint explícito dentro de um método.
- **`gradle-plugin/`**: plugin `dev.flowlens.android`. Usa os artefatos de classes da Android Gradle Plugin (AGP) para registrar `analyze<Variant>Flow` e `check<Variant>Flow` em cada variante de um módulo `com.android.application`.
- **`examples/android-app/`**: aplicativo intencionalmente inseguro para testar a integração e os níveis de evidência do WebView.
- **`examples/gitlab-ci/`**: exemplo de jobs de merge request e tag com gate antes do empacotamento. É um template, não uma pipeline já instalada no aplicativo Mobile.
- **`reports/ovaa/` e `reports/dvac/`**: evidências de avaliações em aplicativos públicos intencionalmente vulneráveis. O [teste DVAC](reports/dvac/README.md) encontrou um candidato de WebView com cabeçalhos e demonstrou a falha esperada do gate.

O protótipo foi desenvolvido com Java 17, Gradle 8.10.2, AGP 8.7.3 e ASM 9.7.1. O exemplo Android usa SDK 35. Esses são os componentes testados no projeto; valide a compatibilidade com as versões do aplicativo de destino.

## Como funciona

```text
fontes Java/Kotlin → compilação da variante → classes antes do R8
                                           ↓
                              analyze<Variant>Flow
                                           ↓
                  analysis.json | findings.json | llm.md
                                           ↓
                     check<Variant>Flow + failOnRules
                                           ↓
                        gate.json + passa ou falha
```

O Gradle fornece classes do aplicativo e dependências no escopo `ALL`. O analisador percorre os métodos, identifica chamadas por assinatura JVM exata e propaga rótulos de fontes para argumentos de sinks dentro do **mesmo método**. O candidato `webview-headers-review` é separado das regras de taint: ele registra chamadas a `WebView.loadUrl(String, Map)` mesmo sem conseguir resolver a origem da URL. A análise pode ser custosa em projetos com muitas dependências; no DVAC, o `analysis.json` completo chegou a 438 MB.

Os relatórios são gravados em `<módulo>/build/reports/flowlens/<variant>/`:

| Arquivo | Uso |
| --- | --- |
| `analysis.json` | Evidência completa: métodos, chamadas, CFG, avisos, achados e limites. Pode ser grande. |
| `findings.json` | Estado da análise e **todos** os achados, sem o inventário volumoso. É a entrada do gate. |
| `llm.md` | Resumo de revisão limitado por quantidade de achados (`maxFindings`, padrão 20) e por 24.000 caracteres Java. Não é um limite de tokens e pode omitir achados; informa quantos foram omitidos. |
| `gate.json` | Decisão de `check<Variant>Flow`: regras em `failOnRules`, total de achados, IDs bloqueados e resultado `pass`/`blocked`. É escrito antes de o gate falhar por achados. |

`check<Variant>Flow` depende de `analyze<Variant>Flow`. Ele falha se a análise for parcial, se um ID de regra configurado não existir ou se houver achados das regras listadas em `failOnRules`. Com a lista vazia, padrão atual, o gate fica **apenas informativo**. `gate.json` registra a decisão quando a análise e a configuração de regras são válidas; erros anteriores à avaliação podem impedir sua geração. Essas tarefas não são conectadas automaticamente a `assemble` ou `bundle`; a pipeline deve chamá-las e fazer a publicação depender do sucesso do gate.

## Executar no aplicativo de exemplo

É necessário ter Java 17 e Android SDK 35/Build Tools 35.0.0 disponíveis (`ANDROID_HOME` ou `local.properties` no exemplo). Na raiz deste repositório:

```sh
./gradlew :core:test :gradle-plugin:test
./gradlew -p examples/android-app :app:analyzeReleaseFlow
```

Abra `examples/android-app/app/build/reports/flowlens/release/findings.json` e `llm.md`. O exemplo inclui uma URL de `Intent` passada ao WebView com mapa de cabeçalhos (`local-url-source`), uma URL fixa com mapa de cabeçalhos (`overload-only`) e uma chamada sem mapa, que não recebe `webview-headers-review`. O [README do fixture](examples/android-app/README.md) descreve os resultados esperados. Para experimentar um bloqueio, configure `failOnRules` no exemplo e execute `./gradlew -p examples/android-app :app:checkReleaseFlow`.

## Integrar em outro repositório Android

Enquanto o plugin não estiver publicado em um repositório Maven, fixe uma revisão deste repositório em `tools/android-flow-lens` (por exemplo, submódulo Git). No `settings.gradle.kts` do aplicativo, adicione `includeBuild` ao bloco `pluginManagement` **já existente**, preservando seus repositórios:

```kotlin
pluginManagement {
    includeBuild("tools/android-flow-lens")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
```

No `build.gradle.kts` do módulo Android de aplicação:

```kotlin
plugins {
    id("com.android.application")
    id("dev.flowlens.android")
}

flowLens {
    maxFindings.set(20) // somente a apresentação compacta; não reduz os achados em findings.json
    failOnRules.set(listOf("webview-headers-review")) // política opcional de bloqueio
    // rulesFile.set(layout.projectDirectory.file("flow-lens-rules.json"))
}
```

Depois execute `./gradlew :app:analyzeReleaseFlow` para gerar os relatórios ou `./gradlew :app:checkReleaseFlow` para aplicar a política. Ajuste `:app` e `Release` conforme módulo, flavors e variante reais. Se `rulesFile` for definido, sua lista JSON **substitui** as regras de taint padrão, em vez de acrescentar regras; veja [examples/rules.json](examples/rules.json). O candidato embutido `webview-headers-review` continua disponível. Use IDs exatos no gate.

Para GitLab, comece pelo [exemplo de CI](examples/gitlab-ci/README.md) e pelo [prompt de integração do Mobile](prompts/integrate-mobile-gitlab.md). O exemplo roda o gate no merge request e novamente na tag, antes do job de empacotamento. `findings.json` e `llm.md` são artefatos comuns de CI; ainda **não** existe exportação no schema SAST nativo do GitLab. Nenhuma configuração foi aplicada ao repositório Mobile por este projeto.

**Quem analisa o relatório?** Na pipeline de exemplo atual, o próprio `checkReleaseFlow` lê `findings.json` e aplica uma decisão determinística baseada nos IDs de `failOnRules`. Nenhum LLM é chamado. Uma pessoa pode abrir `llm.md` para triagem. Para usar GitLab Duo como segunda etapa, adicione um job que receba os artefatos e entregue `llm.md`/`findings.json` ao Duo CLI; veja o [tutorial de integração com o Duo](examples/gitlab-ci/README.md#etapa-opcional-gitlab-duo-lê-os-artefatos). Peça ao Duo para classificar cada candidato, apontar evidências e incertezas e sugerir validação; preserve a decisão final de bloqueio nas regras explícitas e na revisão humana. O Code Review padrão do Duo não consome automaticamente esses artefatos só porque estão publicados pela pipeline. O modelo de LLM dependerá da configuração da instância/grupo e do recurso Duo escolhido; este repositório não seleciona nenhum modelo.

## O que as regras atuais sinalizam

As fontes padrão são os retornos de `Intent.getStringExtra`, `getDataString` e `getData`. Os sinks de taint são o argumento de URL de `WebView.loadUrl(String)`, o argumento SQL de duas sobrecargas de `SQLiteDatabase.execSQL` e o comando de `Runtime.exec(String)`. Isso gera candidatos de navegação WebView com dado não confiável, possível injeção SQL ou possível injeção de comandos **quando o fluxo aparece no mesmo método**. O detector adicional `webview-headers-review` sinaliza `WebView.loadUrl(String, Map)`; `local-url-source` indica origem de `Intent` observada localmente e `overload-only` indica somente a sobrecarga. Ele não lê os nomes/valores do `Map` nem prova vazamento de credenciais.

O [OWASP MASVS](https://mas.owasp.org/MASVS/) é um padrão de verificação com oito grupos de controles, não uma lista que este plugin cobre por inteiro. Os sinais atuais são relevantes a partes de interação com a plataforma e tratamento de entrada não confiável, como [MASWE-0035](https://mas.owasp.org/MASWE/MASVS-PLATFORM/MASWE-0035/) e [MASWE-0050](https://mas.owasp.org/MASWE/MASVS-CODE/MASWE-0050/). O plugin ainda não verifica de forma abrangente armazenamento, criptografia, autenticação/autorização, TLS, privacidade, resiliência, componentes exportados ou conteúdo de JavaScript bridges.

O fluxo de taint é intraprocedural; não há prova de alcançabilidade de componentes Android, ligação entre Activities/Intents, despacho virtual completo, aliases/heap, sanitizadores ou viabilidade de caminhos. Uma chamada desconhecida pode propagar taint ao retorno por aproximação. Portanto, há falsos positivos e falsos negativos, e zero achados **não** significa aplicativo seguro. Revise o código e, quando necessário, valide em execução.

## CLI independente

O mesmo core pode analisar diretórios/JARs de classes fora de um projeto Android Gradle:

```sh
./gradlew :core:standaloneJar
java -jar core/build/libs/flow-lens-cli-0.1.0-SNAPSHOT-all.jar analyze \
  --input <diretorio-de-classes-ou-jar> --output <diretorio-de-relatorios>
java -jar core/build/libs/flow-lens-cli-0.1.0-SNAPSHOT-all.jar explain \
  --report <diretorio-de-relatorios>/analysis.json \
  --method '<owner#name(descriptor)>'
```

Use `--rules <arquivo.json>` para substituir as regras padrão e `--max-findings N` para limitar o resumo. A CLI retorna `0` quando conclui dentro do escopo declarado, `2` em análise parcial e `1` em erro. O JAR do plugin (`./gradlew :gradle-plugin:standaloneJar`) também pode ser construído, mas a integração recomendada para outro projeto é o build incluído acima, que resolve o plugin e suas dependências pelo Gradle.

# GitLab CI para o Android Flow Lens

Este exemplo executa a análise da variante `release` em cada merge request e novamente em cada tag enviada por `git push`. O job de empacotamento da tag depende do sucesso do gate. A análise usa as classes compiladas antes da otimização do aplicativo; ela não examina o APK final.

## Preparação do aplicativo

O projeto Android precisa aplicar o plugin `dev.flowlens.android` ao módulo `:app` e conseguir compilar a variante `release` no runner. Configure Java e o Android SDK exigidos pelo próprio aplicativo. No fixture deste repositório, são Java 17, plataforma Android 35 e Build Tools 35.0.0. Valide a compatibilidade com a versão do Android Gradle Plugin usada pelo aplicativo.

Enquanto o Flow Lens não estiver publicado em um repositório Maven acessível à pipeline, uma integração reproduzível é fixar este repositório como submódulo Git em `tools/android-flow-lens`. Adicione ao bloco `pluginManagement` existente em `settings.gradle.kts`:

```kotlin
pluginManagement {
    includeBuild("tools/android-flow-lens")
    // Preserve os repositories e outras configurações já usados pelo projeto.
}
```

No `plugins` do módulo `:app`, aplique `id("dev.flowlens.android")`. Para que o GitLab Runner busque o submódulo, configure `GIT_SUBMODULE_STRATEGY: recursive` nas variáveis da pipeline ou dos jobs; a [documentação do GitLab](https://docs.gitlab.com/ci/runners/git_submodules/) descreve também os requisitos de acesso ao repositório. O [Gradle](https://docs.gradle.org/current/userguide/composite_builds.html#composite_builds_plugin) documenta `pluginManagement.includeBuild` para plugins ainda não publicados. Se o projeto já usa um mecanismo de distribuição do plugin, adapte apenas a resolução no Gradle.

Defina a política no `app/build.gradle.kts`:

```kotlin
flowLens {
    failOnRules.set(listOf("webview-headers-review"))
}
```

`webview-headers-review` é um sinal embutido de revisão para chamadas a `WebView.loadUrl(String, Map)`. O relatório marca `local-url-source` quando um valor de `Intent` alcança a URL dentro do mesmo método; sem essa evidência local, marca `overload-only`. O detector não conhece o conteúdo do `Map` nem prova que há um cabeçalho de autenticação, vazamento, exploração ou alcançabilidade a partir de um deep link. A política acima bloqueia **ambos** os níveis para exigir revisão humana. O gate falha somente para IDs listados em `failOnRules`; por padrão a lista é vazia. `checkReleaseFlow` depende de `analyzeReleaseFlow`, que gera os relatórios. Análises parciais também falham, para evitar um resultado aparentemente aprovado com cobertura incompleta. Se o aplicativo usa flavors, ajuste o nome da variante, a tarefa `check<Variant>Flow` e o caminho dos relatórios.

Copie [`.gitlab-ci.yml`](.gitlab-ci.yml) para a raiz do repositório Android. Se já existir pipeline, incorpore os jobs e mescle `stages` e `workflow: rules` com os existentes. Mantenha uma regra de merge request diretamente no `.gitlab-ci.yml` principal, e uma regra de tag que inclua **tanto** `flow_lens_release` quanto `package_release`; o `needs` de `package_release` exige que o gate exista na mesma pipeline. Os caminhos de artefatos são relativos à raiz do repositório GitLab. Ajuste `:app` e `app/` se o módulo tiver outro nome. O exemplo supõe um runner que já possua JDK e Android SDK; configure uma imagem ou runner com as versões exigidas pelo seu projeto. Depois de mesclar a configuração, valide-a no [CI Lint](https://docs.gitlab.com/ci/yaml/lint/) do projeto GitLab.

Em merge requests, o job `flow_lens_release` executa `:app:checkReleaseFlow`. Na tag, ele executa o mesmo gate antes de `package_release` chamar `:app:assembleRelease`. Assim, uma aprovação antiga do merge request não substitui a verificação do commit da tag. Assinatura, publicação e deploy, se presentes no projeto, devem depender do mesmo gate. O exemplo apenas empacota um APK e não publica a versão.

Para impedir o merge quando o gate falhar, ative **Settings > Merge requests > Merge checks > Pipelines must succeed** no projeto GitLab. A [documentação do GitLab](https://docs.gitlab.com/user/project/merge_requests/auto_merge/#require-a-successful-pipeline-for-merge) explica esse controle. Um resultado verde ainda significa apenas que a política configurada não encontrou um candidato bloqueante dentro da cobertura declarada.

O job guarda `findings.json` e `llm.md` por sete dias, inclusive quando o gate falha, desde que esses arquivos tenham sido gerados. Isso permite revisar o motivo do bloqueio. O `analysis.json` completo pode ser grande e não é arquivado pelo exemplo; se necessário, configure retenção e acesso adequados antes de adicioná-lo. Os relatórios descrevem candidatos e limites da análise, então um resultado sem achados não prova que a vulnerabilidade é impossível.

Os arquivos acima são **artefatos comuns** do job. Eles não aparecem automaticamente no widget de SAST nem no painel de segurança do GitLab. Para a integração nativa seria preciso converter os achados ao [schema de relatório SAST do GitLab](https://docs.gitlab.com/development/integrations/secure/#report), validar a versão do schema e declarar o arquivo em `artifacts:reports:sast`. Apontar `findings.json` diretamente para `reports:sast` não é válido. Além disso, o GitLab só ingere achados de relatórios de segurança quando o job produtor termina com sucesso; o gate deste exemplo pode falhar por política.

Para verificar a integração antes de ativá-la em uma release, execute `./gradlew :app:checkReleaseFlow` em um projeto Android configurado, inspecione `app/build/reports/flowlens/release/findings.json` e `llm.md`, e confirme o comportamento com casos positivos e negativos conhecidos. Neste repositório, `./gradlew -p examples/android-app :app:analyzeReleaseFlow` gera os relatórios em `examples/android-app/app/build/reports/flowlens/release/`. O fixture tem uma chamada com URL lida de `Intent` e `Map` de cabeçalhos, uma chamada com URL fixa e `Map`, e uma chamada com URL externa sem `Map`. Compare os níveis de evidência nos achados; o caminho entre o deep link e a segunda Activity está fora do modelo atual. Para testar a **falha do gate** nesse fixture, configure também `failOnRules` nele e execute `./gradlew -p examples/android-app :app:checkReleaseFlow`.

Referências do GitLab: [pipelines de merge request](https://docs.gitlab.com/ci/pipelines/merge_request_pipelines/), [regras de workflow para tags](https://docs.gitlab.com/ci/yaml/workflow/), [dependências com `needs`](https://docs.gitlab.com/ci/yaml/needs/) e [artefatos em jobs com falha](https://docs.gitlab.com/ci/yaml/#artifactswhen).

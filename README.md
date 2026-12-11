# Painel de Voos (exercício de concorrência no navegador)

Exercício de programação concorrente em Java que roda inteiramente no navegador. O aluno edita uma
única classe, `FlightBoard`, que controla um painel de partidas de aeroporto com 20 linhas × 30 colunas.
O simulador chama `addRow` e `deleteRow(0)` a partir de várias threads ao mesmo tempo. A tarefa é:

1. tornar `addRow` e `deleteRow` seguros para uso concorrente;
2. fazer `deleteRow` **esperar** enquanto o painel estiver vazio.

O template inicial funciona com uma thread, mas não é seguro: com "Auto add" e "Auto remove" ligados,
o painel se corrompe em poucos segundos.

## Como funciona

- A página tem um editor (CodeMirror) com `FlightBoard.java`, o painel e a saída do programa.
- Cerca de 1,5 s depois que o aluno para de digitar, o código é compilado **no navegador**
  (javac + TeaVM, em `teavm/compiler.wasm`), verificado contra uma lista de construções permitidas e
  executado num Web Worker novo.
- Só são permitidos tipos básicos, `String`, `StringBuilder`, arrays, `Math`, `System.out`,
  `Thread.sleep`, `synchronized`, `wait()`, `notify()` e `notifyAll()`. Qualquer outra coisa
  (`java.util.concurrent`, coleções, criar threads, reflexão, `System.exit`…) é rejeitada com uma
  mensagem que diz o que não é permitido.
- O simulador confere o painel sempre que ele fica parado por 300 ms e avisa:
  - **"Display corrupted"**: o painel não mostra os voos que deveria, na ordem certa (as linhas erradas
    ficam vermelhas);
  - **"Deleted from an empty board"**: uma remoção retornou sem haver nada para remover.
- O contador `adding / removing / waiting` mostra quantas chamadas estão em andamento e quantas
  remoções estão esperando, para que uma espera correta não pareça travamento.
- O painel aceita no máximo 100 voos: com ele cheio, "Add flight" fica desabilitado e "Auto add" pausa.
- "Restart board" recomeça o painel vazio com o mesmo código; "Reset code" volta ao template.
- O código do aluno é salvo no navegador (`localStorage`) a cada alteração. Copiar e colar no editor
  estão desabilitados (é só um desestímulo: as ferramentas de desenvolvedor contornam isso).

## Rodar localmente

Requisitos: JDK 17 e Maven 3.9.

```bash
scripts/build-site.sh   # compila sim/ e checker/ e monta _site/
scripts/serve.sh        # serve _site/ em http://localhost:8000
```

Testes:

```bash
mvn test                                  # simulador e checker (JVM)
~/.local/opt/pw-venv/bin/pytest tests/e2e # página no Chromium headless (Playwright)
```

## Publicar

O workflow `.github/workflows/pages.yml` compila o site e publica no GitHub Pages a cada push na
branch `main`. Em *Settings → Pages*, escolha "GitHub Actions" como origem. Todos os caminhos são
relativos, então o site funciona em `https://<usuário>.github.io/<repositório>/`.

## Estrutura

- `sim/`: API visível ao aluno (`board.HighLevelDisplay`, `board.CharacterDisplay`, `board.Hardware`),
  o template (`board.FlightBoard`, igual a `web/FlightBoard.java`) e o simulador oculto (`board.sim`).
- `checker/`: verificação do bytecode do aluno, compilada pelo TeaVM para `checker.js`.
- `web/`: a página e os dois workers (compilação e simulação).
- `vendor/`: o compilador no navegador e a fonte do painel, com licenças e `SHA256SUMS`.
- `tests/e2e/`: testes da página; `tests/e2e/fixtures/` tem uma solução correta de referência.

## Licenças

- teavm-javac e TeaVM: Apache-2.0 (`vendor/teavm-javac/LICENSE`).
- `compiler.wasm` contém o OpenJDK javac, licenciado sob GPLv2 com a Classpath Exception. A revisão
  exata e o código-fonte correspondente estão em `vendor/teavm-javac/SOURCE.md`; os textos de licença
  estão em `vendor/teavm-javac/openjdk/`.
- Fonte do painel: JetBrains Mono, SIL Open Font License 1.1 (`vendor/jetbrains-mono/OFL.txt`).
- O site publicado inclui todos esses textos em `licenses/`, com link no rodapé.

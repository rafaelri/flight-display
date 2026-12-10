# Painel de Voos no TeaVM — Plano de Implementação

> **Para agentes:** SUB-SKILL OBRIGATÓRIA: use superpowers:subagent-driven-development (recomendado) ou superpowers:executing-plans para implementar este plano tarefa por tarefa. Os passos usam caixas de seleção (`- [ ]`) para acompanhamento.

**Objetivo:** uma página estática em que o aluno edita apenas `board.FlightBoard`. No navegador, a classe é compilada (javac + TeaVM), verificada contra uma allowlist estrita e executada num Web Worker que dirige um painel de partidas de 20 × 30 caracteres. A simulação avisa quando o painel é corrompido ("Display corrupted") ou quando uma remoção retorna com o painel vazio ("Deleted from an empty board").

**Arquitetura:** a mesma da ponte (`/home/cesar/fccpd/single-lane-bridge/single-lane-bridge-teavm`, HEAD `764c91a`):
- a página (JS puro) tem o editor CodeMirror, o desenho no canvas, a saída e o armazenamento;
- um **builder worker** de longa duração usa teavm-javac para compilar o fonte contra `sim.jar`, roda o checker (`checker.js`) e gera Wasm GC com main class `board.sim.Main`;
- um **sim worker** novo a cada build (ou a cada "Restart board") roda o programa e envia frames e saída para a página.

Tudo é reescrito do zero em relação ao projeto Swing original. Nenhuma linha de `se.chalmers.cse` é reaproveitada. A infraestrutura da ponte (binários vendorizados, scripts, checker, workers, fixtures de e2e) é **copiada e adaptada**, conforme o design aprovado.

**Stack:**
- Java 17 (Maven) e JUnit 5.10.2;
- TeaVM 0.17.0 (o plugin Maven gera o checker); teavm-javac vendorizado da ponte;
- CodeMirror 6 via esm.sh;
- JetBrains Mono (OFL) vendorizada como woff2;
- Playwright para Python (Chromium headless);
- GitHub Actions + Pages.

**Spec:** `docs/superpowers/specs/2026-12-10-teavm-flight-display-design.md`

## Decisões que este plano toma sobre o spec (registradas desde já)

1. **Fonte monoespaçada: JetBrains Mono Bold** (subset latin, woff2, do pacote npm `@fontsource/jetbrains-mono` via jsDelivr, versão fixada na execução), com `OFL.txt` do repositório JetBrains/JetBrainsMono. O spec deixava a escolha para quem constrói.
2. **Chamada que lança exceção suspende a verificação de corrupção** até o próximo build ou "Restart board". A contabilidade deixa de ser confiável quando não se sabe se a linha entrou. A saída mostra `Board call failed: <exceção>` seguido de `Checks paused until the board restarts.`. O spec não diz o que fazer com a contabilidade nesse caso.
3. **Ordem das adições sobrepostas:** adições cujas chamadas se sobrepõem no tempo (transitivamente) formam um "grupo" e podem aparecer em qualquer ordem dentro do grupo (algoritmo na Tarefa 2).
4. **O template também é o `FlightBoard` de stub em `sim/src/main/java`** (excluído do `sim.jar`). Um teste garante que `web/FlightBoard.java` é idêntico a ele. Assim os testes na JVM exercitam o template real.

O executor registra estas decisões no ledger como linhas `Plan: Ruling: …`, e a mensagem de entrega as lista para o usuário.

## Restrições globais

- Repo: `/home/cesar/fccpd/flight-display/flight-display-teavm`, repositório git próprio, branch `main`. Nunca dar push. Ambiente: `. ~/.local/opt/env.sh` (JDK 17, Maven 3.9.9). Playwright: `~/.local/opt/pw-venv/bin/pytest`.
- Toda mensagem de commit termina com `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>`.
- Pacotes: API visível `board` (`HighLevelDisplay`, `CharacterDisplay`, `Hardware`, `FlightBoard`); partes ocultas em `board.sim`, e o checker em `board.checker`. Nada de `se.chalmers`.
- Painel: 20 linhas × 30 colunas; capacidade de 100 voos.
- Rebuild ~1,5 s após parar de digitar; salvar a cada mudança e no `pagehide`; chave `flight-display.source`.
- Downloads ≤ 30 MB no primeiro acesso; cada rebuild ≤ 10 s. Chrome/Edge/Firefox obrigatórios, Safari best-effort.
- Textos da interface em inglês, exatamente como no spec: `✔ Built`, `✘ Not built`, `Display corrupted`, `Deleted from an empty board`, `Board call failed: `, `Copy and paste are disabled in the editor.`, `Simulation crashed`, `not responding`.
- Documentação (README, SOURCE.md) em português do Brasil; textos de licença no idioma original.
- Saída longa de testes vai para arquivo no scratchpad; leia apenas o final.

## Foco da revisão

1. **Alarme falso com solução correta sob uso pesado:** cliques rápidos em "Add flight" e "Remove first", combinados com os dois automáticos, nunca devem marcar corrupção. Teste: `DriverTest.correctBoardUnderBurstsIsNeverFlagged` (Tarefa 3).
2. **Remoções esperando quando o build é refeito:** threads presas em `wait()` não podem travar o novo painel, porque o worker antigo é encerrado. Teste e2e: `test_waiting_removal_does_not_survive_restart` (Tarefa 5).
3. **Aluno escreve fora do painel ou caracteres de controle:** `write(25, 40, 'x')` ou `'\n'` não podem quebrar o frame. O aviso é mostrado uma vez. Teste: `GridTest.outOfRangeAndControlCharacters` (Tarefa 1).
4. **"Auto add" ligado e desligado rapidamente:** nunca dois laços de adição ao mesmo tempo. Teste: `DriverTest.togglingAutoAddQuicklyRunsOneLoop` (Tarefa 3).
5. **Painel cheio:** com 100 voos, "Add flight" fica desabilitado e "Auto add" pausa, sem exceção nem alarme. Teste: `DriverTest.fullBoardStopsAddingWithoutFlags` (Tarefa 3) e e2e `test_add_button_disabled_when_full` (Tarefa 5, via gancho de teste).

---

### Tarefa 1: Esqueleto do repo, vendor, API visível e o hardware (Grid)

**Arquivos:**
- Criar: `pom.xml`, `sim/pom.xml`, `.gitignore` (`target/`, `_site/`, `.superpowers/`, `__pycache__/`)
- Copiar da ponte (HEAD `764c91a`), sem alterar: `vendor/teavm-javac/**` (inclusive `openjdk/`, `SHA256SUMS`), `scripts/build-teavm-javac.sh`, `scripts/serve.sh`
- Criar: `scripts/fetch-vendor.sh` (baixa a fonte JetBrains Mono e o `OFL.txt` para `vendor/jetbrains-mono/`, confere `SHA256SUMS`), `vendor/jetbrains-mono/{JetBrainsMono-Bold.woff2,OFL.txt,SHA256SUMS,SOURCE.md}`
- Traduzir para pt-BR: `vendor/teavm-javac/SOURCE.md`
- Criar: `sim/src/main/java/board/{HighLevelDisplay,CharacterDisplay,Hardware}.java`, `sim/src/main/java/board/sim/Grid.java`
- Testar: `sim/src/test/java/board/sim/GridTest.java`

**Interfaces:**
- Produz:
  - `interface HighLevelDisplay { void addRow(String text) throws InterruptedException; void deleteRow(int row) throws InterruptedException; }`
  - `interface CharacterDisplay { int rows(); int cols(); void write(int row, int col, char c); }`
  - `final class Hardware { public static CharacterDisplay display(); public static void install(CharacterDisplay d); }` (`install` é só para `board.sim.Main`; o checker proíbe esse membro ao aluno)
  - `final class Grid implements CharacterDisplay`: `Grid()` com 20×30 espaços; `synchronized write` ignora posições fora do painel (conta e guarda a primeira) e troca chars < 32 por `'?'`; `synchronized String[] rows()` devolve uma cópia (cada linha com 30 chars); `synchronized String takeOutOfRangeWarning()` devolve `"write outside the display at (r,c)"` uma única vez (depois, `null`)
- `sim/pom.xml`: igual ao da ponte, com groupId `board`, artifactId `sim`, `finalName` `sim` e jar excluindo `board/FlightBoard*.class`.

- [ ] **Passo 1: copiar o vendor e os scripts da ponte; rodar `scripts/fetch-vendor.sh`**
  Esperado: `sha256sum -c` OK para `vendor/teavm-javac` e `vendor/jetbrains-mono`.
- [ ] **Passo 2: escrever `GridTest`**

```java
@Test void startsBlank() { assertEquals(" ".repeat(30), new Grid().rows()[19]); assertEquals(20, new Grid().rows().length); }
@Test void writesCharacters() { Grid g = new Grid(); g.write(0, 2, 'S'); assertEquals("  S" + " ".repeat(27), g.rows()[0]); }
@Test void outOfRangeAndControlCharacters() {
    Grid g = new Grid(); g.write(25, 40, 'x'); g.write(-1, 0, 'x'); g.write(1, 0, '\n');
    assertEquals('?', g.rows()[1].charAt(0));
    assertEquals("write outside the display at (25,40)", g.takeOutOfRangeWarning());
    assertNull(g.takeOutOfRangeWarning());
}
@Test void hardwareReturnsInstalledDisplay() { Grid g = new Grid(); Hardware.install(g); assertSame(g, Hardware.display()); }
```

- [ ] **Passo 3: rodar** `mvn -q -pl sim test`. Esperado: falha de compilação (Grid inexistente).
- [ ] **Passo 4: implementar as interfaces, `Hardware` e `Grid`.**
- [ ] **Passo 5: rodar** `mvn -q -pl sim test`. Esperado: 4 testes passando.
- [ ] **Passo 6: commit** `feat: esqueleto, vendor e o hardware do painel`

### Tarefa 2: Contabilidade e verificações (lógica pura)

**Arquivos:**
- Criar: `sim/src/main/java/board/sim/Ledger.java`
- Testar: `sim/src/test/java/board/sim/LedgerTest.java`

**Interfaces:**
- Consome: nada de tarefas anteriores além de `Grid.rows()` no formato de 20 strings de 30 chars.
- Produz `final class Ledger` (todos os métodos `synchronized`; o relógio é injetado como `long nowMs`):
  - `int addStarted(String flight, long nowMs)` devolve o id da chamada; `void addReturned(int id, long nowMs)`
  - `int deleteStarted(long nowMs)`; `void deleteReturned(int id, long nowMs)`
  - `void callFailed(String exception)` suspende as verificações (Decisão 2)
  - `int present()` = adds iniciados − deletes retornados (base da capacidade); `boolean full()` = `present() >= 100`
  - `int adding()`, `int removing()`, `int waiting()`, em que `waiting = flightsShown <= 0 ? removing : max(0, removing − flightsShown)` e `flightsShown = addsReturned − deletesReturned`
  - `boolean quiet(long nowMs)`: `adding()==0 && removing()==waiting()`, nessa condição há ≥ 300 ms
  - `List<String> flags()`: mensagens ativas, sem repetição, em ordem de ocorrência
  - `Set<Integer> check(String[] rows, long nowMs)`: se não estiver quieto ou estiver suspenso, devolve vazio sem mudar nada; senão compara e, havendo diferença, adiciona (uma vez) `Display corrupted — row N shows 'X', expected 'Y'` (X e Y sem espaços à direita, N começando em 0) e devolve as linhas erradas. As linhas erradas ficam "grudadas": a união de todas as já marcadas é devolvida nas chamadas seguintes.
  - Em `deleteReturned`: se `deletesReturned > addsStarted`, a flag `Deleted from an empty board` é adicionada.

**Algoritmo de comparação (não é determinado pelos testes; implemente assim):**
1. Ordene as adições pelo início. Agrupe as consecutivas cujos intervalos [início, retorno] se sobrepõem (transitivamente) em grupos G1, G2, …
2. Seja k = deletes retornados. Descarte grupos inteiros do começo enquanto k ≥ tamanho do grupo. Se sobrar k > 0, o primeiro grupo restante perde k elementos desconhecidos: suas posições aceitam qualquer membro dele.
3. Monte a sequência esperada de "posições", em que cada posição aceita um conjunto de voos (o do seu grupo). As primeiras 20 posições são comparadas com as linhas visíveis (voo completado com espaços até 30). As linhas além da quantidade presente devem estar em branco.
4. Uma linha está errada se o texto não está no conjunto da sua posição ou se já foi usado por outra linha. A mensagem usa como "expected" o primeiro voo do conjunto ainda não usado (ou vazio).

- [ ] **Passo 1: escrever `LedgerTest`** (tempos em ms; `rowsOf(...)` é um helper do teste que completa até 20 linhas de 30 chars):

```java
@Test void sequentialAddsAndDeletesMatch() {
    Ledger l = new Ledger();
    l.addReturned(l.addStarted("SK 1", 0), 10); l.addReturned(l.addStarted("LH 2", 20), 30);
    l.deleteReturned(l.deleteStarted(40), 50);
    assertTrue(l.check(rowsOf("LH 2"), 400).isEmpty()); assertTrue(l.flags().isEmpty());
}
@Test void notCheckedUntilQuietFor300ms() {
    Ledger l = new Ledger(); l.addReturned(l.addStarted("SK 1", 0), 100);
    assertTrue(l.check(rowsOf(), 300).isEmpty()); assertTrue(l.flags().isEmpty());
    assertEquals(Set.of(0), l.check(rowsOf(), 400));
    assertEquals(List.of("Display corrupted — row 0 shows '', expected 'SK 1'"), l.flags());
}
@Test void overlappingAddsMayAppearInEitherOrder() {
    Ledger l = new Ledger(); int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
    l.addReturned(a, 100); l.addReturned(b, 110);
    assertTrue(l.check(rowsOf("B", "A"), 500).isEmpty());
}
@Test void deleteOfOverlappingGroupAcceptsEitherSurvivor() {
    Ledger l = new Ledger(); int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
    l.addReturned(a, 100); l.addReturned(b, 110); l.deleteReturned(l.deleteStarted(120), 130);
    assertTrue(l.check(rowsOf("A"), 500).isEmpty());
}
@Test void duplicatedRowIsCorrupt() {
    Ledger l = new Ledger(); int a = l.addStarted("A", 0), b = l.addStarted("B", 5);
    l.addReturned(a, 100); l.addReturned(b, 110);
    assertEquals(Set.of(1), l.check(rowsOf("A", "A"), 500));
}
@Test void deleteReturningOnEmptyBoardIsFlagged() {
    Ledger l = new Ledger(); l.deleteReturned(l.deleteStarted(0), 1);
    assertEquals(List.of("Deleted from an empty board"), l.flags());
}
@Test void blockedDeleteCountsAsWaitingAndBoardStaysQuiet() {
    Ledger l = new Ledger(); l.deleteStarted(0);
    assertEquals(1, l.waiting()); assertTrue(l.quiet(400));
}
@Test void deleteRunningWhileRowsExistIsNotQuiet() {
    Ledger l = new Ledger(); l.addReturned(l.addStarted("A", 0), 10); l.deleteStarted(20);
    assertEquals(0, l.waiting()); assertFalse(l.quiet(1000));
}
@Test void failedCallPausesChecks() {
    Ledger l = new Ledger(); l.addReturned(l.addStarted("A", 0), 10); l.callFailed("java.lang.RuntimeException: x");
    assertTrue(l.check(rowsOf(), 1000).isEmpty());
}
@Test void fullAtOneHundred() {
    Ledger l = new Ledger(); for (int i = 0; i < 100; i++) l.addStarted("F" + i, i);
    assertTrue(l.full()); assertEquals(100, l.present());
}
@Test void corruptRowsStick() {
    Ledger l = new Ledger(); l.addReturned(l.addStarted("A", 0), 10);
    l.check(rowsOf("X"), 400);
    assertEquals(Set.of(0), l.check(rowsOf("A"), 800));
}
@Test void onlyVisibleRowsAreCompared() {
    Ledger l = new Ledger(); for (int i = 0; i < 25; i++) l.addReturned(l.addStarted("F" + i, i * 10), i * 10 + 5);
    String[] first20 = new String[20]; for (int i = 0; i < 20; i++) first20[i] = "F" + i;
    assertTrue(l.check(rowsOf(first20), 1000).isEmpty());
}
```

- [ ] **Passo 2: rodar** `mvn -q -pl sim test -Dtest=LedgerTest`. Esperado: falha de compilação.
- [ ] **Passo 3: implementar `Ledger`** com o algoritmo acima.
- [ ] **Passo 4: rodar** o mesmo comando. Esperado: 12 testes passando.
- [ ] **Passo 5: commit** `feat: contabilidade e verificações do painel`

### Tarefa 3: Template, driver, frame e Main (com a prova de ausência de alarme falso)

**Arquivos:**
- Criar: `sim/src/main/java/board/FlightBoard.java` (o template; excluído do jar), `web/FlightBoard.java` (cópia idêntica)
- Criar: `sim/src/main/java/board/sim/{Flights,Driver,Frame,Web,Main}.java`
- Testar: `sim/src/test/java/board/sim/{DriverTest,FrameTest,TemplateTest,FlightsTest}.java`, `sim/src/test/java/board/sim/CorrectBoard.java` (solução de referência correta, só para testes), `tests/e2e/fixtures/FlightBoardCorrect.java` (mesma solução, com `class FlightBoard` no pacote `board`, para os testes e2e), `tests/e2e/fixtures/FlightBoardNoFlash.java` (correta e sem piscar, para o teste de painel cheio)

**Interfaces:**
- Consome: `Grid`, `Ledger`, `Hardware` (Tarefas 1–2).
- Produz:
  - **Template `FlightBoard implements HighLevelDisplay`**: campo `private final CharacterDisplay display = Hardware.display();`, `String[] text = new String[100]`, `int usedRows`, `updateRow`, `flashRow(row, ms)` (70 ms apagada / 130 ms acesa, `Thread.sleep`), `addRow` (escreve em `usedRows`, pisca 1000 ms e só então incrementa), `deleteRow` (desloca para cima; pisca a linha oculta que entra em vista; não faz nada se vazio). Os comentários do template (em inglês, como a interface) explicam a tarefa: segurança entre threads, `deleteRow` deve esperar enquanto vazio, o painel nunca recebe mais de 100 voos e a lista de construções permitidas. Usa apenas construções permitidas. A `CorrectBoard` é o template com `synchronized` nos dois métodos e `while (usedRows == 0) wait();` + `notifyAll()` no `addRow`.
  - `final class Flights`: `Flights(long seed)`, `String next()`, de formato `"%-2s %-4d  %-14s %02d:%02d"` com no máximo 30 chars. Número do voo único por execução (contador a partir de 1000); companhia/cidade/hora vêm da semente.
  - `final class Driver`: `Driver(HighLevelDisplay board, Grid grid, Ledger ledger, Flights flights, int[] addPauseMs, int[] removePauseMs, PrintStream out)`, em que as pausas são `{min, max}` (produção: `{200, 1500}` e `{500, 2500}`). Métodos: `void add()` (ignorado se `ledger.full()`), `void remove()`, `void setAutoAdd(boolean)`, `void setAutoRemove(boolean)`. Cada chamada roda numa thread nova. Um laço automático usa um contador de geração, então ligar e desligar rapidamente nunca deixa dois laços vivos. O laço de adição espera enquanto `ledger.full()` (sondando a cada 100 ms). Exceção numa chamada: `out.println("Board call failed: " + e)`, `ledger.callFailed(...)` e a chamada (ou o laço) termina. Quando a verificação é suspensa pela primeira vez, imprime `Checks paused until the board restarts.`
  - `final class Frame`: `static String encode(Ledger l, Grid g, Set<Integer> corrupt, boolean full)`. Primeira linha: `adding|removing|waiting|full(0/1)|linhasCorrompidas(separadas por vírgula)|flags(separadas por "\t")`. Depois vêm as 20 linhas do painel separadas por `\n`.
  - `Web`: `@JSBody postFrame(String)` → `self.postMessage({type:'frame',data})`; `@JSBody pollCommand()` lê `self.__commands.shift()` (`null` se vazio). Comandos: `add`, `remove`, `autoAdd:1`, `autoAdd:0`, `autoRemove:1`, `autoRemove:0`.
  - `Main.main`: cria a `Grid`, chama `Hardware.install(grid)` e depois `new FlightBoard()`. Uma thread de frames a cada 40 ms chama `ledger.check(grid.rows(), agora)`, imprime `takeOutOfRangeWarning()` se houver e posta o frame. Uma thread de comandos sonda a cada 50 ms. Exceção no construtor: `Program stopped: <exceção>`.

- [ ] **Passo 1: escrever os testes.** Os testes do driver usam pausas `{0, 30}`, rodam com tempo real e esperam o painel ficar quieto antes de verificar (helper `settle(ledger, grid)`: chama `check` a cada 50 ms até `quiet` por 400 ms ou 30 s).

```java
// TemplateTest
@Test void webTemplateIsTheSameFile() throws Exception {
    assertEquals(Files.readString(Path.of("src/main/java/board/FlightBoard.java")), Files.readString(Path.of("../web/FlightBoard.java")));
}
// FlightsTest
@Test void flightsAreUniqueAndFit() { Flights f = new Flights(1); Set<String> seen = new HashSet<>();
    for (int i = 0; i < 500; i++) { String s = f.next(); assertTrue(s.length() <= 30); assertTrue(seen.add(s)); } }
// FrameTest
@Test void encodesCountersFlagsAndRows() { /* Ledger com 1 delete esperando, Grid com "SK" na linha 0, corrupt={3} */
    String[] lines = Frame.encode(l, g, Set.of(3), false).split("\n", -1);
    assertEquals("0|1|1|0|3|", lines[0]); assertEquals(21, lines.length); assertTrue(lines[1].startsWith("SK")); }
// DriverTest
@Test void correctBoardWithBothAutosIsNeverFlagged()          // 8 s com os dois automáticos; depois desliga, settle; flags() vazio
@Test void correctBoardUnderBurstsIsNeverFlagged()            // 30× add() e 30× remove() intercalados, mais os automáticos por 5 s; settle; flags() vazio
@Test void correctBoardRemoveOnEmptyWaits()                  // remove() → após 300 ms waiting()==1 e flags() vazio; add() → settle; waiting()==0, flags() vazio
@Test void templateGetsCorruptedWithBothAutos()               // template FlightBoard, automáticos por até 20 s: flags() contém algo que começa com "Display corrupted"
@Test void templateRemoveOnEmptyIsFlagged()                  // template: remove() → flags() == ["Deleted from an empty board"]
@Test void fullBoardStopsAddingWithoutFlags()                 // HighLevelDisplay de teste correto e sem flash (synchronized, só guarda e escreve); 120× add() e autoAdd por 2 s: present()==100, nenhuma exceção na saída, flags() vazio
@Test void togglingAutoAddQuicklyRunsOneLoop()               // board de teste que conta chamadas concorrentes de addRow; liga/desliga 20× em 200 ms e deixa ligado 1 s: máximo de concorrência == 1
@Test void exceptionIsReportedAndPausesChecks()               // board que lança RuntimeException("boom") no addRow: saída contém "Board call failed: java.lang.RuntimeException: boom" e "Checks paused until the board restarts."
```

- [ ] **Passo 2: rodar** `mvn -q -pl sim test`. Esperado: falha de compilação (classes inexistentes).
- [ ] **Passo 3: implementar o template, `CorrectBoard`, `Flights`, `Driver`, `Frame`, `Web` e `Main`.** Ajuste as pausas de produção se `templateGetsCorruptedWithBothAutos` não falhar o template em até ~5 s no navegador (anote no ledger).
- [ ] **Passo 4: rodar** `mvn -q -pl sim test > $SCRATCH/sim.txt 2>&1; tail -20 $SCRATCH/sim.txt`. Esperado: todos passando (4 + 12 + 11 novos = 27).
- [ ] **Passo 5: commit** `feat: template, driver e frames do painel`

### Tarefa 4: Checker

**Arquivos:**
- Copiar e adaptar da ponte: `checker/pom.xml` (mainClass `board.checker.web.CheckerExport`), `checker/src/main/java/board/checker/Checker.java`, `checker/src/main/java/board/checker/web/CheckerExport.java`, `checker/src/test/java/board/checker/{CheckerTest,Javac}.java`

**Interfaces:**
- Produz `checker.js` (ES2015) exportando `check(name: string, bytes: Int8Array): string` (problemas separados por `\n`; `""` = ok), igual à ponte.
- Mudanças em relação à ponte:
  - `OWN = "board/FlightBoard"`;
  - em `ALLOWED_CLASSES`, troca `bridge/TrafficController` por `board/HighLevelDisplay`, `board/CharacterDisplay`, `board/Hardware`;
  - `board/Hardware` só permite o membro `display`;
  - as verificações de estrutura passam a dizer `FlightBoard must not be abstract`, `FlightBoard must implement HighLevelDisplay` e `FlightBoard needs a public constructor with no arguments`;
  - qualquer `board/sim/*` é rejeitado como `Not allowed: board.sim.X`.

- [ ] **Passo 1: adaptar `CheckerTest`** (mesmos casos da ponte, com fontes `FlightBoard`). Novos casos:

```java
@Test void templateIsAllowed()            // compila web/FlightBoard.java → check vazio
@Test void correctSolutionIsAllowed()     // tests/e2e/fixtures/FlightBoardCorrect.java → vazio
@Test void hardwareInstallIsRejected()    // "Hardware.install(null);" → contém "Not allowed: board.Hardware.install"
@Test void simClassesAreRejected()        // "board.sim.Grid g = null;" → contém "Not allowed: board.sim.Grid"
@Test void mustImplementHighLevelDisplay()// → contém "FlightBoard must implement HighLevelDisplay"
@Test void constructorWithArgsOnly()      // → contém "FlightBoard needs a public constructor with no arguments"
```

- [ ] **Passo 2: rodar** `mvn -q test`. Esperado: os novos testes falham (ou não compilam) antes da adaptação de `Checker`.
- [ ] **Passo 3: adaptar `Checker`.**
- [ ] **Passo 4: rodar** `mvn -q package` e depois `ls checker/target/checker/checker.js`. Esperado: testes passando e o arquivo presente.
- [ ] **Passo 5: commit** `feat: checker do FlightBoard`

### Tarefa 5: Página, workers e testes e2e

**Arquivos:**
- Copiar e adaptar da ponte: `web/{index.html,style.css,app.js,builder-worker.js,sim-worker.js}`, `web/licenses/index.html`, `scripts/build-site.sh`, `tests/e2e/{conftest.py,test_checker_js.py,test_base_path.py}`
- Criar: `tests/e2e/test_page.py`

**Interfaces:**
- Consome:
  - de `sim.jar`: `board.sim.Main`;
  - de `checker.js`: `check`;
  - o formato do frame da Tarefa 3;
  - os comandos `add`, `remove`, `autoAdd:1/0`, `autoRemove:1/0`.
- Diferenças em relação à ponte:
  - **builder:** fonte `FlightBoard.java`, mainClass `board.sim.Main`.
  - **sim-worker:** a mensagem `{type:"cmd", cmd}` empilha em `self.__commands`.
  - **app.js:**
    - guarda o último `wasm` bem-sucedido em `lastWasm`;
    - **Restart board** (`#restart`) chama `startSimulation(lastWasm)` (worker novo) e desmarca os toggles;
    - **Reset code** (`#reset`) mantém o `confirm` da ponte;
    - os botões `#add`, `#remove` e os checkboxes `#auto-add`, `#auto-remove` enviam comandos;
    - `#add` fica `disabled` quando o frame diz `full=1`;
    - `#counters` mostra `adding: A  removing: R  waiting: W`;
    - flags têm prioridade sobre `✔ Built` no status (a primeira flag aparece no status; todas vão para a saída uma vez);
    - linhas corrompidas são pintadas com fundo vermelho;
    - painel em amarelo `#ffd84a` sobre `#14161a`, fonte `"JetBrains Mono"` em negrito, com grade de células discreta;
    - novo build ou restart desmarca os toggles;
    - `STORAGE_KEY = "flight-display.source"`;
    - bloqueio de copiar/colar e o watchdog de 3 s idênticos aos da ponte;
    - ganchos de teste: `window.__lastFrame` (objeto já decodificado `{adding, removing, waiting, full, corrupt, flags, rows}`), `__editor`, `__template`, `__results`.
  - **build-site.sh:** copia `vendor/jetbrains-mono/JetBrainsMono-Bold.woff2` para `_site/fonts/` e `OFL.txt` para `_site/licenses/JetBrainsMono-OFL.txt`; não há Font Awesome; o restante é igual à ponte.
  - **licenses/index.html:** lista TeaVM, OpenJDK (LICENSE, ASSEMBLY_EXCEPTION, ADDITIONAL_LICENSE_INFO) e JetBrains Mono.
  - Em caso de falha ao carregar o CodeMirror, `#status` mostra `✘ Editor failed to load — check your connection and reload.` (corrige o M-7 da ponte aqui).

- [ ] **Passo 1: escrever `tests/e2e/test_page.py`.** Copie da ponte os helpers (`open_page`, `wait_status`, `rebuild`, `wait_built`) e os testes de: compile error, forbidden (`java.util.concurrent.Semaphore`, `java.util.ArrayList`, `System.exit`), reload, edição salva antes de recarregar, busy loop, só a última edição vale, flood de println, storage bloqueado, não-ASCII, recursos versionados, crash, construtor com argumentos, licenças (com `JetBrainsMono-OFL.txt` no lugar do Font Awesome) e copiar/colar. Novos testes:

```python
CORRECT = (Path(__file__).parent / "fixtures/FlightBoardCorrect.java").read_text()

def frame(page): return page.evaluate("window.__lastFrame")

def test_template_builds_and_add_shows_flight(page, site_url):      # Add flight → em até 3 s rows[0] não está em branco
def test_template_corrupts_with_both_autos(page, site_url):          # marca os dois toggles → status contém "Display corrupted" em até 30 s; frame(page)["corrupt"] não vazio
def test_template_remove_on_empty_is_flagged(page, site_url):        # Remove first → status contém "Deleted from an empty board"
def test_correct_solution_is_not_flagged(page, site_url):            # rebuild(CORRECT); toggles por 10 s; desliga; espera 3 s; frame flags == [] e status começa com "✔ Built"
def test_correct_remove_on_empty_waits(page, site_url):              # rebuild(CORRECT); Remove first → "waiting: 1" em #counters; Add flight → "waiting: 0" e sem flags
def test_waiting_removal_does_not_survive_restart(page, site_url):   # rebuild(CORRECT); Remove first; clica #restart → waiting 0, painel vazio; Add flight → rows[0] mostra um voo (nenhuma remoção antiga o consumiu)
def test_restart_keeps_code_and_clears_flags(page, site_url):        # template, Remove first → flag; #restart → flags == [] e o texto do editor não mudou
def test_add_button_disabled_when_full(page, site_url):              # rebuild(fixtures/FlightBoardNoFlash.java); clica Add 100×; #add está disabled; frame["full"] is True
def test_corrupt_rows_are_red(page, site_url):                       # após a corrupção, o pixel no meio de uma linha corrompida tem R > 150 e G < 100
```

- [ ] **Passo 2: rodar** `~/.local/opt/pw-venv/bin/pytest -q tests/e2e > $SCRATCH/e2e.txt 2>&1; tail -20 $SCRATCH/e2e.txt`. Esperado: falhas, porque a página ainda não existe ou é a da ponte.
- [ ] **Passo 3: adaptar os arquivos web e `build-site.sh`.**
- [ ] **Passo 4: rodar** o mesmo comando. Esperado: todos passando. Tire uma captura de tela (`page.screenshot`) do painel com voos e confira visualmente a legibilidade.
- [ ] **Passo 5: commit** `feat: página, workers e testes e2e do painel`

### Tarefa 6: CI, README e medição

**Arquivos:**
- Copiar da ponte: `.github/workflows/pages.yml`
- Criar: `README.md` (pt-BR): o que é, como rodar localmente (`scripts/build-site.sh` + `scripts/serve.sh`), como publicar, regras para o aluno, licenças (incluindo a nota OpenJDK GPLv2 + Classpath Exception com a revisão de `SOURCE.md`)

- [ ] **Passo 1: medir** o tamanho de `_site` (`du -sh _site`, esperado ≤ 30 MB) e o tempo de um rebuild no e2e (esperado ≤ 10 s). Registre ambos no ledger.
- [ ] **Passo 2: escrever o README e copiar o workflow.**
- [ ] **Passo 3: rodar a suíte completa:** `mvn -q test && ~/.local/opt/pw-venv/bin/pytest -q tests/e2e`. Esperado: tudo passando.
- [ ] **Passo 4: commit** `ci: publicar no GitHub Pages; README em pt-BR`

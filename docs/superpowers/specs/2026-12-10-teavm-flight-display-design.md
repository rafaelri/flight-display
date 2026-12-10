# Flight Display em TeaVM — Design

Data: 2026-12-10

## Intenção

O exercício flight-display (`../flight-display`, Java/Swing,
`se.chalmers.cse`) está indo para o navegador, construído do mesmo jeito que a
ponte de uma só faixa em TeaVM (`/home/cesar/fccpd/single-lane-bridge/single-lane-bridge-teavm`).

- Os alunos editam **uma única classe**, o display de alto nível. Neste projeto
  ela se chama `FlightBoard`.
- Eles podem usar apenas Java básico mais `synchronized`, `wait` e `notify`/`notifyAll`.
- Eles a veem conduzir na hora um painel de partidas de aeroporto.
- O trabalho fica salvo no navegador.

O template de onde eles partem funciona, mas **não é thread-safe**. A tarefa do
aluno é:

- tornar `addRow`/`deleteRow` seguros quando várias threads os chamam;
- fazer `deleteRow` esperar enquanto o painel estiver vazio, em vez de
  silenciosamente não fazer nada.

A simulação mostra quando o painel fica corrompido.

O projeto original não é reaproveitado:

- sem o namespace `se.chalmers.cse`;
- sem Swing;
- sem código copiado.

O template é uma reescrita do zero da mesma ideia: linhas guardadas num array,
`addRow` escreve a linha e a faz piscar, e `deleteRow` desloca as linhas para
cima.

## Objetivos

- **Hospedagem.** Totalmente client-side, hospedado no GitHub Pages e com deploy
  pelo GitHub Actions.
- **Uma página.**
  - Um editor Java CodeMirror 6 mostrando `FlightBoard`, ao lado do painel em
    execução.
  - Os controles do painel abaixo dele.
  - Uma área de status/saída na parte de baixo.
- **Rebuild ao editar.** Editar dispara um rebuild cerca de 1,5 s depois que a
  digitação para. Um build bem-sucedido reinicia o painel com a nova classe,
  vazio.
- **Salvo no navegador.** O código é salvo a cada alteração e restaurado na
  próxima visita, mesmo que não compile.
- **Regras aplicadas com rigor.** As mesmas regras da ponte: o mesmo checker de
  allowlist, e qualquer coisa fora dela é rejeitada com uma mensagem que
  identifica o culpado. Além disso:
  - a classe do aluno precisa implementar `HighLevelDisplay`;
  - ela precisa ter um construtor público sem argumentos.
- **Conduzindo o painel.** Dois botões e dois toggles:
  - **Add flight** e **Remove first** iniciam, cada um, uma chamada avulsa numa
    thread nova.
  - **Auto add** e **Auto remove** rodam, cada um, uma thread que chama o
    método em laço, com pausas aleatórias curtas (o comportamento que o `Main3`
    pretendia ter).
- **Corrupção visível.** A simulação confere o painel e mostra:
  - **"Display corrupted"**, com as linhas erradas destacadas;
  - **"Deleted from an empty board"**, quando um delete retornou embora não
    houvesse nada para remover.
- **Espera visível.** A página mostra quantas remoções estão esperando no
  momento, para que um `deleteRow` bloqueante correto espere de forma visível e
  não seja confundido com um travamento.

## Fora do escopo

- Compilação no servidor, contas, submissão ou correção.
- Editar qualquer coisa além de `FlightBoard`.
- Um método `clear()`: ele não faz parte do exercício.
- `deleteRow(n)` arbitrário vindo do driver. O driver só chama `deleteRow(0)`. O
  parâmetro continua lá para bater com o material do curso.

## Anti-objetivos (uma falha mesmo que funcione)

- Os alunos precisarem ler o código da simulação.
- Uma construção proibida escapar.
- O trabalho do aluno se perder ao recarregar, num build com falha ou numa
  leitura com falha.
- Um bug do aluno congelar o editor ou exigir recarregar a página para se
  recuperar. Isso inclui deadlocks, busy loops, enxurradas de println e
  crashes.
- Uma solução **correta** ser reportada como corrompida em algum momento (um
  falso alarme).
- Rodar o template não mostrar corrupção em poucos segundos usando Auto add +
  Auto remove.
- Qualquer vestígio do namespace ou do código do projeto antigo.

## Restrições

- A mesma toolchain, as mesmas versões fixadas e os mesmos navegadores-alvo da
  ponte:
  - teavm-javac (Wasm GC) para compilar no navegador;
  - o checker de allowlist compilado pelo TeaVM para JS;
  - Chrome/Edge/Firefox obrigatórios, Safari best-effort.
- Download inicial ≤ 30 MB, e cada rebuild ≤ 10 s.
- As obrigações de licença do OpenJDK, do TeaVM e da fonte são tratadas como na
  ponte depois das correções da revisão dela: os textos de licença vão em
  `licenses/`, e a revisão do JDK fica registrada.

## Abordagens

1. **Reaproveitar a arquitetura da ponte, copiada para um repo novo
   (escolhida).**
   - As peças: CodeMirror, um builder worker (teavm-javac mais o checker), um
     worker de simulação novo a cada build e a página desenhando num canvas.
   - Já comprovada no navegador, inclusive `wait`/`notify` entre threads.
   - Copiar em vez de compartilhar uma biblioteca mantém os dois exercícios
     independentes. Cada um pode mudar sem quebrar o outro. Scripts de build
     duplicados são um custo aceito.
2. **Um app compartilhado com vários exercícios** (um site, vários exercícios).
   - Menos duplicação, mas acopla os dois repos e exige um design para escolher
     exercícios que ninguém pediu.
   - Rejeitada: YAGNI.
3. **CheerpJ ou outro runtime.**
   - Rejeitada pelos mesmos motivos da ponte: a dependência de licença/CDN e um
     download pesado.

O usuário escolheu: o aluno edita **apenas a classe do display de alto nível**
("A").

## O que o aluno vê e edita

### API fornecida (compilada, oculta; pacote `board`)

```java
public interface HighLevelDisplay {
    void addRow(String text) throws InterruptedException;
    void deleteRow(int row) throws InterruptedException;
}

public interface CharacterDisplay {      // the "hardware"
    int rows();                          // 20
    int cols();                          // 30
    void write(int row, int col, char c);
}
```

A classe do aluno obtém seu display por meio de um inicializador de campo fixo:
`private final CharacterDisplay display = Hardware.display();`.

- `Hardware.display()` é um acessor estático fornecido que retorna o painel da
  simulação em execução.
- Isso preserva o construtor público sem argumentos exigido.

### Template `FlightBoard.java` (pacote `board`; o texto exato fica a cargo do builder, as restrições estão aqui)

O template é uma reescrita do zero do comportamento original do `JDisplay2`:

- Ele mantém `String[] text = new String[100]` e `int usedRows`.
- `updateRow(row, str)` escreve os caracteres e completa com espaços. Ele só
  mexe no hardware quando `row < display.rows()`.
- `flashRow(row, ms)` apaga e reescreve a linha a cada 200 ms (70 ms apagada,
  130 ms visível) durante `ms` milissegundos, usando `Thread.sleep`.
- `addRow`:
  - escreve em `usedRows`;
  - faz a linha piscar por 1000 ms;
  - depois incrementa `usedRows`. É o intervalo longo antes do incremento que
    torna as condições de corrida visíveis.
- `deleteRow(row)`:
  - se `row < usedRows`, desloca as linhas seguintes para cima, decrementa
    `usedRows` e apaga a linha liberada;
  - se uma linha oculta (índice ≥ 20) rolar para a área visível, faz ela
    piscar;
  - caso contrário, não faz nada. Esse "caso contrário" é o bug: deveria
    esperar.
- Os comentários no template explicam:
  - o que o aluno precisa alcançar (thread safety, mais a espera quando vazio);
  - quais construções são permitidas.
- Ele usa apenas construções permitidas e **compila e roda** do jeito que é
  entregue.

## A simulação (oculta)

### Painel de hardware

- Uma grade de 20 × 30 caracteres pertencente à simulação.
- `write` é thread-safe no nível de um único caractere, e nada além disso. O
  hardware nunca esconde as condições de corrida do aluno.
- Escritas fora da grade são ignoradas e contadas. Elas são reportadas uma vez,
  na saída, como "write outside the display at (r,c)".

### Driver

- As strings de voo são geradas, únicas e com ≤ 30 caracteres, como `SK 1402  GOTHENBURG    12:05`.
  O número do voo é único em cada execução da simulação, então toda linha é
  distinguível.
- **Add flight:**
  - inicia uma thread que chama `addRow(next flight)`;
  - vários cliques iniciam várias chamadas concorrentes.
- **Remove first:** inicia uma thread que chama `deleteRow(0)`.
- **Auto add:** um laço de `addRow` com pausas aleatórias de 200–1500 ms.
  Desligar o toggle para o laço depois da chamada em andamento.
- **Auto remove:** o mesmo para `deleteRow(0)`, com pausas aleatórias de
  500–2500 ms. Esses números são meus; ajuste-os para que o template quebre
  visivelmente em poucos segundos.
- **Painel cheio (escolha "A" do usuário).** O painel comporta no máximo 100
  voos, batendo com o `new String[100]` do template. Quando o número de adds
  iniciados menos deletes retornados chega a 100:
  - **Add flight** fica desabilitado (acinzentado);
  - **Auto add** pausa até que algo seja removido.
  Os alunos **não** fazem `addRow` esperar quando está cheio. Os comentários do
  template mencionam o limite de 100.
- Uma exceção vinda de um método do aluno imprime `Board call failed: <exception>`
  e encerra aquela chamada ou laço. A simulação continua rodando.
- O driver registra, para cada chamada, quando ela começou e retornou, e qual
  voo ela adicionou.

### Verificações (as regras exatas são decisão minha, ajustadas para evitar falsos alarmes)

**1. "Deleted from an empty board".**
- Disparada quando um `deleteRow(0)` retorna enquanto o número de chamadas de
  delete que já retornaram excede o número de chamadas de add que já começaram.
- Uma implementação bloqueante correta nunca consegue dispará-la.

**2. "Display corrupted".**
- Verificada apenas quando o painel está **quieto**:
  - nenhuma chamada de add ou delete em andamento, com exceção das remoções que
    estão esperando;
  - essa condição se mantém há ≥ 300 ms (assim uma piscada nunca conta).
- Quando o painel está quieto, as linhas esperadas são os voos ainda presentes,
  do mais antigo para o mais novo, mostrados nas 20 primeiras linhas; o resto
  fica em branco.
  - "Voos ainda presentes" significa: os voos adicionados, menos os *k* mais
    antigos, onde *k* é o número de deletes que retornaram.
  - Os deletes feitos pelo aluno são sempre FIFO a partir da linha 0.
  - Só adds cujas chamadas **se sobrepuseram no tempo** podem aparecer em
    qualquer ordem.
- Cada linha da grade que não bate é destacada. O status mostra "Display
  corrupted — row N shows '…', expected '…'" (só a primeira divergência).
  Ele permanece até o próximo build ou até **Restart board**.

**Prova contra falsos alarmes.** O builder precisa entregar testes que rodem uma
implementação de monitor de referência correta por:
- todas as combinações de botões e toggles;
- uma execução de stress.

Esses testes não podem mostrar nenhum flag de corrupção, enquanto o template
precisa receber um.

### Frames e comandos (mesmo padrão da ponte)

- **Frames:** o worker de simulação envia um frame a cada 40 ms. Um frame
  contém:
  - as 20 strings das linhas;
  - as contagens de add/delete em andamento;
  - o número de remoções esperando;
  - os índices das linhas corrompidas;
  - as mensagens de flag atuais.
- **Comandos:** a página envia `add`, `remove`, `autoAdd on|off` e
  `autoRemove on|off`. Não há reset dentro do worker; veja Restart board.

## Página

```
+------------------------------+-------------------------------------+
| FlightBoard.java (editor)    |  DEPARTURES                         |
|                              |  ┌───────────────────────────────┐  |
|                              |  │SK 1402  GOTHENBURG    12:05   │  |
|                              |  │LH 2210  FRANKFURT     12:20   │  |
|                              |  │   (20 × 30, yellow on dark)   │  |
|                              |  └───────────────────────────────┘  |
|                              | [Add flight] [Remove first]         |
|                              | [ ] Auto add   [ ] Auto remove      |
|                              | adding: 1  removing: 0  waiting: 2  |
+------------------------------+-------------------------------------+
| ✔ Built 14:02 — board restarted                         [Reset]   |
| output                                                             |
+--------------------------------------------------------------------+
```

- **Painel.**
  - Desenhado num canvas: caracteres monoespaçados amarelos sobre um fundo
    escuro, com uma grade de células suave.
  - As linhas corrompidas ganham fundo vermelho.
- **Fonte.** Uma webfont monoespaçada livre, incluída no projeto (decisão
  minha). Ela é licenciada sob OFL e sua licença vai em `licenses/`.
- **Linha de status.** Os mesmos estados da ponte: preparando, fazendo build,
  build feito, build não feito, rejeitado, sem resposta, crash. Os flags de
  corrupção e de "deleted from an empty board" também aparecem aqui, e têm
  prioridade sobre "✔ Built".
- **Dois controles (decisão minha):**
  - **Restart board** mantém o código. Ele inicia um worker de simulação novo a
    partir do mesmo `app.wasm` compilado, então o painel fica vazio, os flags
    são limpos e os toggles ficam desligados. É um worker novo, e não um
    comando dentro do worker: threads do aluno presas em `wait()` não podem ser
    mortas dentro de um worker, e elas escreveriam no painel estático
    `Hardware`.
  - **Reset code** restaura o template, depois de uma caixa de confirmação.
    Isso significa um rebuild e, portanto, um painel novo.
- **Código salvo.** Ele é guardado com uma chave própria,
  `flight-display.source`. Se o storage estiver bloqueado, o template é usado e
  um aviso é mostrado.
- **Depois de cada build** os toggles são desligados, porque o painel reinicia
  vazio.

## Lições aproveitadas da ponte (todas obrigatórias)

- **Builds.**
  - Uma fila de build que guarda só a requisição mais nova.
  - Resultados antigos são descartados.
  - O arquivo de código precisa se chamar `FlightBoard.java`, sem diretório de
    pacote.
- **Workers.** Um worker de simulação novo a cada build, com o antigo
  encerrado. O watchdog roda por 3 s depois do primeiro frame, não a partir da
  criação do worker.
- **Saída.**
  - A saída do putchar vem em unidades de código UTF-16, decodificadas com
    `String.fromCharCode`.
  - A saída é agrupada por animation frame e limitada a 100 000 caracteres.
- **Relato de crashes.** Um trap do Wasm (como um stack overflow) ou qualquer
  erro do worker é mostrado como "Simulation crashed", nunca como "✔ Built".
- **Verificações de estrutura do checker** (da revisão da ponte):
  - a classe do aluno implementa a interface;
  - ela tem um construtor público sem argumentos;
  - ela não é abstrata.
- **Concatenação de strings.** A concatenação de strings via indy só é
  permitida pela regra de bootstrap.
- **Salvamento.** Salvar a cada alteração e no `pagehide`.
- **Sem copiar e colar.** O editor bloqueia copiar, recortar, colar e
  arrastar-e-soltar, e mostra "Copy and paste are disabled in the editor."
  (commit da ponte posterior a `798fbbb`). É só um desestímulo: dá para
  contornar pelas devtools.
- **Tratamento de erros.** Uma falha ao carregar a CDN/o editor mostra uma
  mensagem, e não um travamento silencioso.

## Estrutura do repo (decisão minha)

`/home/cesar/fccpd/flight-display/flight-display-teavm`, com seu próprio
repositório git, tendo `main` como branch. Ele espelha a ponte:

- `sim/` (pacote `board`, mais `board.sim` para as partes ocultas);
- `checker/`;
- `web/`;
- `vendor/`;
- `scripts/`;
- `tests/e2e/`;
- `.github/workflows/pages.yml`.

Os binários vendorizados do teavm-javac e os scripts de build são copiados do
repo da ponte **depois** do commit de correções da revisão dela, que está em
andamento em 2026-12-10. Esse commit adiciona `licenses/`, a revisão do JDK
registrada, o relato de crashes, as verificações de estrutura do checker e o
salvamento a cada alteração. A implementação deste projeto só começa quando
esse commit existir, e copia as versões da ponte dessas peças em vez de
escrever as próprias.

## Testes

- **Testes unitários na JVM** para a simulação:
  - a contabilidade do driver;
  - as duas verificações, incluindo a prova contra falsos alarmes descrita
    acima;
  - a codificação dos frames.
- **Testes unitários do checker**, adaptados aos novos nomes de classe e de
  interface.
- **Testes e2e com Playwright:**
  - o template faz build;
  - Auto add + Auto remove com o template dá "Display corrupted";
  - uma solução de referência correta não dá nenhum flag numa execução de
    ~10 s;
  - Remove first num painel vazio mostra "waiting: 1" com a solução correta, e
    "Deleted from an empty board" com o template;
  - Auto add sozinho com uma solução correta para em 100 voos, sem exceção e
    sem flag (pode ser um teste na JVM com pausas curtas);
  - copiar/colar está bloqueado;
  - um import proibido é rejeitado;
  - um erro de compilação é mostrado;
  - o código persiste depois de recarregar a página;
  - um busy loop é reportado como "not responding";
  - o caminho base funciona.

## Deixado para o builder

- O texto exato do template, o gerador de strings de voo e as faixas de pausa.
- Os detalhes do layout do canvas e a escolha da fonte monoespaçada (OFL).
- O conteúdo do README.

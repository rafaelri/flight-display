# teavm-javac (compilado a partir do código-fonte)

Compilador Java no navegador: OpenJDK javac (jdk25u) + TeaVM 0.17.0, compilado para WebAssembly GC.

- Projeto: https://github.com/konsoletyper/teavm-javac (de Alexey Andreev, o autor do TeaVM)
- Compilado em 2026-12-09 a partir do commit b89345ad (2026-11-22, "Switch to stable TeaVM version")
  com JDK 25, usando scripts/build-teavm-javac.sh: compiler.wasm, compiler.wasm-runtime.js,
  compile-classlib-teavm.bin, runtime-classlib-teavm.bin.
- Por que não os arquivos de teavm.org/playground: eles são de junho de 2025, anteriores à correção
  de outubro de 2025 do teavm-javac que aplica o @Rename do TeaVM à sua biblioteca de classes; com
  eles o javac não consegue resolver Object.wait()/notify()/notifyAll().
- Licença: Apache-2.0. O repositório do teavm-javac não tem arquivo LICENSE, mas seus fontes trazem
  cabeçalhos Apache-2.0; o LICENSE aqui é o texto Apache-2.0 do TeaVM.
- compiler.wasm também contém o OpenJDK javac da revisão do jdk25u
  6c48f4ed707bf0b15f9b6098de30db8aae6fa40f (`jdk.revision` do teavm-javac em gradle.properties),
  licenciado sob GPLv2 com a Classpath Exception. Código-fonte correspondente:
  https://github.com/openjdk/jdk25u/tree/6c48f4ed707bf0b15f9b6098de30db8aae6fa40f
  (arquivo .zip: https://github.com/openjdk/jdk25u/archive/6c48f4ed707bf0b15f9b6098de30db8aae6fa40f.zip),
  além do teavm-javac em https://github.com/konsoletyper/teavm-javac/tree/b89345ad.
  openjdk/LICENSE, openjdk/ASSEMBLY_EXCEPTION e openjdk/ADDITIONAL_LICENSE_INFO foram copiados
  sem alterações desse .zip.

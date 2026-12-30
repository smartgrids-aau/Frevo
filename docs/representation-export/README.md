# Exporting an evolved representation as source code

*Tomasz Sosnowski, Smart Grids Group, Alpen-Adria-Universität Klagenfurt —
version 0.2, 20 June 2017. Markdown rendering of the original report; the
LaTeX sources are in [`source/`](source).*

> **Status in this repository.** The Java side of this work is part of FREVO
> (`AbstractRepresentation.getC()`, `helper/CMinusLexer`, `helper/CMinusParser`,
> `helper/RepresentationToIntermediate`, the *Export the source code* menu of
> the details window and the `-e` command-line switch). The data files it needs
> at run time were never committed upstream: the per-representation templates
> (`FullyMeshedNet.template`, …), the language files (`Java.stg`, `Python.stg`)
> and the ANTLR grammar the parser was generated from. Without them every export
> ends in a `FileNotFoundException`. The overhaul replaces the mechanism while
> keeping its central idea — *one exporter per representation plus one code
> generator per language instead of one exporter per pair*; see
> [`ROADMAP.md`](../ROADMAP.md), stage 5.

## Abstract

FREVO is a tool for learning and evolving software agents in a simulated
environment. It has potential for robotics, where an agent, once evolved,
operates a robot in the real world. To use an agent for that purpose it must
first be transformed from FREVO's internal representation into code in the
programming language of the target system. Since there are several kinds of
agents and several programming languages, a generic solution is needed. This
work develops one.

## 1 Introduction

There are many problems and benchmarks for autonomous software agents, and
many possible agents, including different kinds of neural networks (Hebbian
networks, fully connected networks, …). Developing a specialised tool for every
agent–problem combination is impractical.

FREVO addresses this with a general tool for agent learning: ready-to-use
problems, generic representations (usually some kind of neural network), and
evolutionary design — a whole population of agents is evolved over many
generations.

Many FREVO problems, such as the search for light, come from robotics. The
evolved behaviour is therefore a good candidate for software that is uploaded
to a robot, which is how the need to export agents to embedded systems arose.

Because there are many representations *and* many target languages, a custom
exporter for every representation–language pair would not scale. The export
is therefore done in two steps: the representation is exported to an
intermediate language, and the intermediate language is translated to the
target language. That needs one exporter per representation and one code
generator per target language.

```
 FREVO representation ──string template──▶ Arduino C (without container class
                                           declaration and libraries)
                                              │
                    parsing and translating   ├──▶ code in a target language
                 appending fixed declarations └──▶ full Arduino C code
```

## 2 Intermediate language

Several candidates were considered.

* **XML** is flexible and could be tailored exactly to the task, but it is a
  blank page: every schema and parser would have to be developed from scratch.
* **An existing programming language** is a well-defined standard with a
  syntax suited to programming, and it can be one of the target languages at
  the same time. Translating between languages is tricky in general, but a
  perfect translator is not needed — only the constructs FREVO representations
  use have to be translated.
* **Java bytecode** is an intermediate language for the JVM languages, but it
  is designed to be turned into machine code, not into another programming
  language.

The choice fell on a subset of **Arduino C**. It is mainstream and well known
in robotics, it is the most important target language, and it is the most
restrictive of the targets, so translating *from* it is easier than *to* it.
Two difficulties remain: Arduino C differs from standard C (numeric ranges
vary between boards), and a function cannot return an array.

## 3 Rendering a representation to Arduino C

Representations are rendered with the *StringTemplate* library. Every
representation has a template file that contains an Arduino C implementation
of the representation with template parameters in place of concrete values.
FREVO fills the template with the parameters of one representation instance
(weights, biases, …); the result is valid Arduino C.

![Fragment of the string template file of FullyMeshedNet](stringtemplate.png)

*Fragment of the template of `FullyMeshedNet`. Parameters include arrays; in
the rendered file the arrays are initialised with constants.*

![Fragment of rendered Arduino C](arduino.png)

*Fragment of the rendered Arduino C code.*

Two details needed a workaround:

* **Returning arrays.** Arduino C cannot return an array from a function. The
  usual workaround, pointers, is not acceptable because some target languages
  have no pointers. A container class whose only public field is an array is
  returned instead.
* **Array sizes.** Computing the size of an array in C does not translate to
  other languages, so the size is passed as a separate argument.

Constant parts — the declaration of the container class and library imports —
are not rendered but appended at the very end, so they are not part of the
intermediate code that is translated into other languages.

![Rendered Arduino C with the container class declaration](arduino2.png)

## 4 Parsing and translating to other languages

General-purpose translators exist (for example Google Web Toolkit, Java to
JavaScript), but they restrict what the source may use. Instead of a general
C translator, only the constructs needed by FREVO representations are
handled.

The parser for Arduino C is generated with *ANTLR*, which works together with
StringTemplate (same author). The grammar file is compiled into Java classes
that parse Arduino C and render code in another language through string
templates:

```
java -cp antlr-3.1.1.jar org.antlr.Tool <grammar file>
```

![Fragment of the grammar file](grammar.png)

The grammar and the generated classes depend only on the *parsed* language.
The *target* language depends only on a language file with templates, which
can be exchanged without touching FREVO.

Supported mathematical functions: `floor`, `ceil`, `round`, `sin`, `cos`,
`sinh`, `cosh`, `tan`, `tanh`, `exp`, `log`, `log10`, `sqrt`, `pow`, `abs`.

![Fragment of the language file for Java](java.png)

*Fragment of the language file with the string templates for Java.*

![Fragment of translated Python](python2.png)

*Python translated by the parser (without class declaration and imports).*

## 5 Known problems

* Some variable names of the original FREVO code are reserved words in other
  languages and had to be changed.
* Functions return a container object with an array instead of an array.
* The size of an array is passed as an argument.
* To use global variables in Python functions, every function lists all
  globals with `global`; local variables must not reuse those names.
* The body of `if`/`else` and of loops must be in curly brackets.
* Arrays have one or two dimensions only.
* All variable declarations of a block are moved to its beginning.

## 6 Tutorials

### 6.1 GUI

Open a result file (`File → Open → Results`) and the details window of a
representation. Its *Export the source code* menu lists the available
languages: C plus one entry per language file (`*.stg`) found in the FREVO
directory. After choosing a language a file dialog asks where to save the
code.

![Details window with the "Export the source code" menu](frame.png)

The FREVO directory must contain the language files and the template file of
the representation (`<RepresentationName>.template`); otherwise the export
fails.

### 6.2 Command line

```
launch_Frevo.bat -e "[parameters]"
```

| parameter        | meaning                                                              | default |
|------------------|----------------------------------------------------------------------|---------|
| `filename`       | result file with the populations (mandatory)                         |         |
| `out`            | output file (mandatory)                                              |         |
| `language`       | `C` or the name of a language file without extension                 | `C`     |
| `population`     | index of the population in the result file, starting at 0            | `0`     |
| `representation` | index of the representation in the population, starting at 0         | `0`     |

Parameters are `name=value` pairs separated by spaces, commas or semicolons,
in any order:

```
launch_Frevo.bat -e "filename=Pong_g199.zre out=pong.py language=Python population=0 representation=5"
```

### 6.3 Adding a representation

Create a template file `<RepresentationName>.template` with the Arduino C
code of the representation and template parameters in place of its values,
and override `AbstractRepresentation.getC()` so that it loads the template and
sets all parameters (`StringTemplate.setAttribute()`).

### 6.4 Adding a language

Create a language file `<LanguageName>.stg` with all string templates used by
the parser; start from an existing language file. A missing template is
reported with its name. Language files live in the FREVO directory.

## Acknowledgement

The research leading to these results has received funding from the European
Union Horizon 2020 research and innovation programme under grant agreement
No 731946 (project CPSwarm).

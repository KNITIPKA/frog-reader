---
title: Frog Reader — Obsidian Markdown parity test
aliases:
  - Frog Markdown Test
  - Renderer QA
tags:
  - frog-parity
  - qa/markdown
status: testing
rating: 4.5
completed: false
created: 2026-12-04
updated: 2026-12-04T14:21:00
related: "[[Companion Note]]"
cssclasses:
  - frog-parity-test
empty:
---

# Frog Reader × Obsidian — Markdown parity test

Тест рендеринга, а не учебник. Каждый раздел содержит реальную разметку, не только её исходный код. Сравнивать в Obsidian **Reading view** (не Source mode и не Live Preview), без сторонних плагинов и CSS. Для проверки вложений распаковать ZIP и сохранить структуру папок. Цвета, шрифты и размеры могут отличаться между темами: сравнивай прежде всего семантику, расположение и отсутствие сырой разметки.

Метки: **CORE** — базовая или расширенная разметка Obsidian; **APP** — функциональность приложения/vault; **PROBE** — экспериментальная совместимость, не гарантированная Obsidian; **PLUGIN** — требуется сторонний плагин. Разделы с PROBE и PLUGIN не считать ошибками паритета автоматически.

## 01 — Headings and typography [CORE]

# H1 — Заголовок первого уровня
## H2 — Заголовок второго уровня
### H3 — Заголовок третьего уровня
#### H4 — Заголовок четвёртого уровня
##### H5 — Заголовок пятого уровня
###### H6 — Заголовок шестого уровня

Setext H1
=========

Setext H2
---------

### Заголовок с **жирным**, *курсивом* и `кодом`

Обычный текст. **Жирный через звёздочки.** __Жирный через подчёркивания.__ *Курсив через звёздочки.* _Курсив через подчёркивания._ ***Жирный курсив.*** ___Жирный курсив 2.___ ~~Зачёркнуто.~~ ==Выделено.==

**Жирный и _вложенный курсив_ внутри.** *Курсив и **жирный** внутри.* ~~**Жирный зачёркнутый**~~. ==**Жирное выделение**==. **==Выделение внутри жирного==**. ~~==Зачёркнутое выделение==~~.

==🔴Красный== · ==🟠Оранжевый== · ==🟡Жёлтый== · ==🟢Зелёный== · ==🔵Синий== · ==🟣Фиолетовый==. Обычный ==цвет темы==. Цветные маркеры должны интерпретироваться поддерживающей их версией Obsidian, а не оставаться обычными эмодзи.

Українська: ґ, є, ї, і, п'єса. English: naïve, café. Deutsch: Größe, Straße, äöü. Polski: Łódź. Ελληνικά: αβγ. 日本語: 日本語. العربية: مرحبا بالعالم. עברית: שלום עולם. Emoji: 🐸 📚 🧑‍💻 🇺🇦. Combining: é vs é.

## 02 — Paragraphs, whitespace and escapes [CORE]

Абзац A, первая строка.
Абзац A, вторая строка (soft break; зависит от Strict line breaks).

Абзац B, первая строка с двумя пробелами в конце.  
Абзац B, вторая строка.

Строка с обратной косой чертой в конце.\
Следующая строка (CommonMark hard break).

HTML break: первая<br>вторая<br/>третья.

Пробелы: A     B. Неразрывные: A&nbsp;&nbsp;&nbsp;&nbsp;B. Entities: &amp; &lt; &gt; &quot; &copy; &#169; &#x1F438;.



После нескольких пустых строк (обычно один межабзацный интервал).

\*не курсив\* \_не курсив\_ \*\*не жирный\*\* \#не тег \~\~не зачёркнуто\~\~ \[скобки\] \`не код\` \| pipe \\ backslash.

1\. Это не нумерованный список.

foo_bar_baz, snake_case, a*b*c, 2 * 3 = 6, $20 и $30 (проверка ложных совпадений).

## 03 — Horizontal rules [CORE]

***

---

___

* * *

- - -

## 04 — Lists [CORE]

- Минус
- **Жирный** пункт
  - Вложенность 2
    - Вложенность 3
      - Вложенность 4
  - Возврат на уровень 2
- Последний пункт

* Звёздочка
* Второй

+ Плюс
+ Второй

1. Первый
2. Второй
   1. Вложенный ordered
   2. Вложенный ordered
      - Смешанный unordered
3. Третий

7. Список начинается с 7
8. Продолжение
9. Конец

1) Скобка вместо точки
2) Второй

1. Автонумерация
1. Автонумерация
1. Автонумерация

- Плотный список
- Второй пункт

- Разреженный список, первый абзац.

  Второй абзац того же пункта.

  > Цитата внутри пункта.

  ```python
  print("code inside list")
  ```

- Второй пункт разреженного списка.

## 05 — Task lists [CORE + APP]

- [ ] Не выполнено (попробуй нажать)
- [x] Выполнено
- [X] Заглавный X
- [-] Нестандартный символ минус
- [?] Нестандартный символ вопроса
- [/] Нестандартный символ slash
- [!] Нестандартный символ восклицания
- [ ] Родитель
  - [x] Дочерняя задача
  - [ ] Вторая дочерняя
    - [ ] Третий уровень

1. [ ] Нумерованная задача
2. [x] Нумерованная выполненная задача

Obsidian трактует нестандартный символ как выполненное состояние; особые значки могут зависеть от темы. В читалке интерактивное изменение файла — отдельная функция, не обязательная для визуального паритета.

## 06 — Blockquotes [CORE]

> Простая цитата с **жирным** и *курсивом*.
>
> Второй абзац цитаты.
>
> > Вложенная цитата.
> >
> > > Третий уровень.
>
> - Пункт внутри цитаты
> - Второй пункт
>
> 1. Число
> 2. Число
>
> `inline code` и [ссылка](https://obsidian.md).

> Цитата с ленивым продолжением
эта строка без знака цитаты (CommonMark lazy continuation).

## 07 — Callouts: all types and aliases [CORE]

> [!note] Note
> Обычная заметка.

> [!abstract] Abstract
> Краткое описание.

> [!summary] Summary alias
> Синоним abstract.

> [!tldr] TLDR alias
> Синоним abstract.

> [!info] Info
> Информация.

> [!todo] Todo
> Действие.

> [!tip] Tip
> Совет.

> [!hint] Hint alias
> Синоним tip.

> [!important] Important alias
> Синоним tip.

> [!success] Success
> Успех.

> [!check] Check alias
> Синоним success.

> [!done] Done alias
> Синоним success.

> [!question] Question
> Вопрос.

> [!help] Help alias
> Синоним question.

> [!faq] FAQ alias
> Синоним question.

> [!warning] Warning
> Предупреждение.

> [!caution] Caution alias
> Синоним warning.

> [!attention] Attention alias
> Синоним warning.

> [!failure] Failure
> Ошибка результата.

> [!fail] Fail alias
> Синоним failure.

> [!missing] Missing alias
> Синоним failure.

> [!danger] Danger
> Опасность.

> [!error] Error alias
> Синоним danger.

> [!bug] Bug
> Баг.

> [!example] Example
> Пример.

> [!quote] Quote
> Цитата.

> [!cite] Cite alias
> Синоним quote.

> [!frog-unknown] Unknown type
> Без CSS ожидается fallback note.

> [!TIP] Uppercase identifier
> Регистр идентификатора не важен.

> [!note]
> Заголовок по умолчанию.

> [!tip] Только заголовок, без тела

> [!question]- Folded by default
> Этот текст скрыт до нажатия. **Ответ: 42.**

> [!success]+ Expanded by default
> Этот текст виден, но его можно свернуть.

> [!info] **Форматированный** заголовок с `кодом`
> Абзац с ==выделением==, [ссылкой](https://obsidian.md) и $x^2$.
>
> - [x] Чекбокс
> - Пункт
>
> | A | B |
> | --- | --- |
> | 1 | 2 |
>
> ```js
> const frog = "inside callout";
> ```
>
> > [!tip]- Вложенный сворачиваемый callout
> > Второй уровень.
> >
> > > [!example] Третий уровень
> > > Глубокая вложенность.

## 08 — Tables [CORE]

| Left | Center | Right |
| :--- | :---: | ---: |
| Alpha | Beta | 100 |
| Long long long text | middle | 2.50 |
| **bold** | *italic* | ~~old~~ |
| ==highlight== | `code` | $x^2$ |
| [Web](https://obsidian.md) | [[Companion Note\|Alias]] | 42 |
| A \| B | line 1<br>line 2 | <u>underline</u> |
| ![[assets/test.png\|80]] | ![SVG\|80](assets/test.svg) | image |
| Empty next | | |

No outer pipes | Also works
-- | --
A | B
C | D

| Wide table column 1 | Wide table column 2 | Wide table column 3 | Wide table column 4 | Wide table column 5 | Wide table column 6 |
| --- | --- | --- | --- | --- | --- |
| Long unbreakable: ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789 | Long cell with several words that should wrap | **Bold content** | `long_code_identifier_1234567890` | More data | Last cell |

## 09 — Code [CORE]

Inline code: `val frog = 42`, `` `backticks inside code` ``, `**not bold**`, `[[not a link]]`, `$notMath$`, `a < b && b > c`.

```
Plain code, no language
    indentation preserved
**no Markdown formatting**
```

```kotlin
// Unicode + Kotlin highlighting
fun greet(name: String): String = "Hello, $name!"
val colors = listOf("green", "blue")
println(greet("Frog"))
```

```python
from math import sqrt
# Syntax highlighting
print(sqrt(144))
```

```javascript
const obj = { name: "frog", ok: true, count: 42 };
console.log(obj.name);
```

```json
{"name":"frog","enabled":true,"values":[1,2,3],"empty":null}
```

```yaml
name: Frog
features:
  - markdown
  - reading
```

```html
<div class="example">Not rendered as HTML</div>
```

```diff
- old line
+ new line
 unchanged
```

```bash
printf '%s\n' 'Hello, Frog'
```

```sql
SELECT name, score FROM books WHERE score > 3 ORDER BY score DESC;
```

~~~text
Tilde fenced block
~~~

    Four spaces make an indented code block.
    **literal markup**

````markdown
Nested fences must stay visible:
```js
console.log("nested");
```
````

```unknown-language-frog
Unknown language: should degrade to plain code without losing content.
```

```text
This_is_a_deliberately_very_long_code_line_to_test_horizontal_scrolling_instead_of_overflow_or_truncation_012345678901234567890123456789012345678901234567890123456789
```

## 10 — Links, anchors and tags [CORE + APP]

[External link](https://obsidian.md "Link title") · <https://example.com> · https://example.com · <test@example.com> · [Email](mailto:test@example.com).

[Reference-style link][obs-docs] · [Collapsed reference][] · [Shortcut reference].

[obs-docs]: https://obsidian.md/help "Documentation"
[Collapsed reference]: https://example.com
[Shortcut reference]: https://example.org

[Markdown relative link](Companion%20Note.md) · [Markdown heading link](Companion%20Note.md#Target%20heading).

[[Companion Note]] · [[Companion Note.md]] · [[Companion Note|Custom display name]] · [[Companion Note#Target heading|Heading alias]] · [[Companion Note#Parent#Child|Nested heading]] · [[Companion Note#^sample-block|Block link]].

[[#Target anchor|Jump within this file]] · [Markdown anchor](#target-anchor) · [[#^local-block|Local block link]].

[[Missing Note QA|Unresolved link — intentional]]. Не нажимай, если не хочешь создать новый файл.

[Obsidian URI (пример, имя vault условное)](obsidian://open?vault=Frog-Markdown-Test&file=Companion%20Note.md).

#frog-parity #qa/markdown #qa/markdown/advanced #тест #українська #snake_case #kebab-case #2026test #1984 (числовой тег невалиден) #TAG #tag.

### Target anchor

Это целевой абзац для внутренней ссылки. Он содержит **жирный текст**. ^local-block

- Отдельный пункт с ID ^list-item-id
- Второй пункт

> Целая цитата, имеющая собственный идентификатор.

^quote-block

## 11 — Footnotes and comments [CORE]

Обычная сноска[^1], именованная сноска[^frog-note], повторное использование[^1], многострочная сноска[^multi]. Inline footnote.^[Эта сноска должна работать в Reading view.] Сноска с форматированием[^rich].

[^1]: Первая сноска с обратной ссылкой.
[^frog-note]: Именованная сноска.
[^multi]: Первая строка.
  Продолжение с отступом.

    Второй абзац сноски.
[^rich]: **Жирный**, *курсив*, `code`, [web](https://obsidian.md).

Видимый текст A. %%HIDDEN INLINE OBSIDIAN COMMENT%% Видимый текст B.

%%
HIDDEN MULTILINE OBSIDIAN COMMENT

# HIDDEN HEADING
- HIDDEN LIST
%%

<!-- HIDDEN HTML COMMENT -->

Если видишь текст HIDDEN в режиме чтения, соответствующая обработка комментариев отсутствует.

## 12 — HTML inline styling [CORE + PROBE]

<u>Подчёркивание</u> · <strong><u>Жирный + подчёркивание</u></strong> · **<u>Markdown bold + HTML underline</u>** · <em><u>Курсив + подчёркивание</u></em> · <s>HTML strike</s> · <del>deleted</del> · <ins>inserted</ins>.

H<sub>2</sub>O · x<sup>2</sup> · 10<sup>−6</sup> · <small>Small text</small> · <mark>HTML highlight</mark> · <kbd>Ctrl</kbd> + <kbd>Shift</kbd> + <kbd>P</kbd> · <abbr title="HyperText Markup Language">HTML</abbr> · <samp>output</samp> · <var>x</var> · <code>HTML code</code>.

<span style="color:#e74c3c">Красный текст</span> · <span style="color:#2980b9">Синий</span> · <span style="background-color:#f1c40f;color:#222">Цвет фона</span> · <span style="font-size:1.5em">Большой текст</span> · <span style="font-family:monospace">Monospace</span> · <span style="letter-spacing:0.2em">SPACED</span>.

<span style="text-decoration:underline wavy #e74c3c">Волнистое подчёркивание (probe)</span> · <ruby>漢字<rt>かんじ</rt></ruby> (ruby, probe) · <bdi>العربية 123</bdi>.

## 13 — HTML block layout [CORE + PROBE]

<div style="text-align:center">Центрированный текст.</div>

<div style="text-align:right">Текст справа.</div>

<div style="border:2px solid #3498db;border-radius:10px;padding:12px;background-color:#3498db20"><strong>HTML card</strong><br>Рамка, радиус, отступ, прозрачный фон.</div>

<div style="display:flex;gap:12px"><div style="flex:1;border:1px solid;padding:8px">Left column</div><div style="flex:1;border:1px solid;padding:8px">Right column</div></div>

<details><summary>HTML details — нажми, чтобы раскрыть</summary><p>Скрытое содержимое с <strong>жирным</strong> текстом.</p></details>

<details open><summary>HTML details open</summary><p>По умолчанию раскрыто.</p></details>

<figure><img src="assets/test.png" width="180" alt="Test image"><figcaption>Figure caption (probe: local HTML path)</figcaption></figure>

<table><thead><tr><th colspan="2">Merged header</th></tr></thead><tbody><tr><td rowspan="2">Rowspan</td><td>A</td></tr><tr><td>B</td></tr></tbody></table>

<dl><dt>Term</dt><dd>Definition one.</dd><dt>Second term</dt><dd>Definition two.</dd></dl>

<progress value="65" max="100">65%</progress> <meter value="0.7">70%</meter> (probe)

<div dir="rtl">العربية: هذا نص من اليمين إلى اليسار. 123</div>

<div>**Markdown inside a block HTML element** should remain literal in Obsidian. <strong>HTML bold works.</strong></div>

<span>**Markdown in inline HTML**</span> (compare parser boundaries).

## 14 — Images and dimensions [CORE + APP]

Локальная PNG, стандартный Markdown:

![Test PNG](assets/test.png "PNG title")

Локальная PNG, Wikilink:

![[assets/test.png]]

Ширина 120 px, пропорциональная высота:

![[assets/test.png|120]]

Ширина 180, высота 90:

![[assets/test.png|180x90]]

Markdown alt + размер:

![Test PNG|140](assets/test.png)

![Test PNG|180x90](assets/test.png)

Reference image: ![Reference PNG][local-png]

[local-png]: assets/test.png "Reference image title"

SVG: ![[assets/test.svg|180]]

JPEG: ![JPEG|180](assets/test.jpg)

WebP: ![WebP|180](assets/test.webp)

AVIF: ![AVIF|180](assets/test.avif)

BMP: ![BMP|180](assets/test.bmp)

Animated GIF: ![[assets/test.gif|180]]

Filename with spaces and Unicode: ![Unicode path|180](assets/Тест%20image.png)

Linked image: [![Clickable image|100](assets/test.png)](https://example.com)

Remote image (requires internet): ![Remote SVG|120](https://raw.githubusercontent.com/github/explore/main/topics/markdown/markdown.png)

Missing image (intentional): ![ALT TEXT — missing image](assets/missing.png)

## 15 — Transclusion and attachments [APP]

### Whole note embed

![[Companion Note]]

### Heading embed

![[Companion Note#Target heading]]

### Block embed

![[Companion Note#^sample-block]]

### Local block embed

![[#^local-block]]

### List embed

![[Companion Note#^sample-list]]

### Audio, video, PDF and Canvas

WAV: ![[assets/tone.wav]]

MP3: ![[assets/tone.mp3]]

OGG: ![[assets/tone.ogg]]

MP4: ![[assets/clip.mp4]]

PDF whole: ![[assets/sample.pdf]]

PDF page 2: ![[assets/sample.pdf#page=2]]

PDF page 2 with height 240: ![[assets/sample.pdf#page=2&height=240]]

Canvas embed (may show shapes without text): ![[assets/sample.canvas]]

Links to attachments: [[assets/sample.pdf|PDF file]] · [MP3](assets/tone.mp3) · [[assets/clip.mp4|Video]].

## 16 — MathJax / LaTeX [CORE]

Inline: $E=mc^2$, $\frac{a}{b}$, $\sqrt{x^2+1}$, $\alpha+\beta\to\gamma$, $\text{frog}$, $\mathrm{d}x$.

$$
\int_0^1 x^2\,dx=\frac{1}{3}
$$

$$
\begin{pmatrix}
1 & 2 & 3\\
4 & 5 & 6\\
7 & 8 & 9
\end{pmatrix}
$$

$$
\begin{aligned}
(a+b)^2 &= a^2+2ab+b^2\\
\sum_{k=1}^{n} k &= \frac{n(n+1)}{2}
\end{aligned}
$$

$$
f(x)=\begin{cases}
x^2 & x\ge0\\
-x & x<0
\end{cases}
$$

$$
\underbrace{a+a+\dots+a}_{n\text{ terms}}=na,\qquad \boxed{42},\qquad \color{blue}{x^2}
$$

Equation with tag:

$$
a^2+b^2=c^2\tag{1}
$$

Literal escaped dollars: \$5.00 and \$10.00. Math in code is literal: `$x^2$`.

## 17 — Mermaid diagrams [CORE, version-dependent subtypes]

### Flowchart

```mermaid
flowchart TD
  A[Open Markdown] --> B{Supported?}
  B -->|Yes| C[Render]
  B -->|No| D[Fallback]
  C --> E((Done))
  D --> E
  style C fill:#b5e7ae,stroke:#367b39,color:#222
```

### Flowchart with internal link [APP]

```mermaid
graph LR
  A[Companion Note] --> B[Obsidian-Parity-Test]
  class A,B internal-link;
```

### Sequence

```mermaid
sequenceDiagram
  participant U as User
  participant F as Frog Reader
  U->>F: Open .md
  activate F
  F-->>U: Render content
  deactivate F
```

### Class diagram

```mermaid
classDiagram
  class Book {
    +String title
    +open()
  }
  class Reader {
    +render()
  }
  Reader --> Book
```

### State diagram

```mermaid
stateDiagram-v2
  [*] --> Idle
  Idle --> Reading: open
  Reading --> Idle: close
  Reading --> [*]
```

### Entity relationship

```mermaid
erDiagram
  BOOK ||--o{ CHAPTER : contains
  BOOK {
    string title
    int id
  }
  CHAPTER {
    string name
  }
```

### Gantt

```mermaid
gantt
  title Renderer QA
  dateFormat YYYY-MM-DD
  section Tests
  Basic :a1, 2026-12-04, 2d
  Advanced :after a1, 3d
```

### Pie

```mermaid
pie showData
  title Formats
  "Markdown" : 60
  "EPUB" : 30
  "PDF" : 10
```

### Timeline

```mermaid
timeline
  title QA milestones
  2026-12 : Markdown : Images
  2027-01 : Math : Diagrams
```

### Git graph

```mermaid
gitGraph
  commit
  branch feature
  checkout feature
  commit
  checkout main
  merge feature
```

### User journey

```mermaid
journey
  title Open a book
  section Import
    Select file: 5: User
    Parse file: 4: App
  section Read
    Display: 5: User, App
```

### Mindmap

```mermaid
mindmap
  root((Markdown))
    Basic
      Bold
      Lists
    Advanced
      Math
      Mermaid
```

### Quadrant, XY chart, Sankey and newer diagram types [PROBE]

Поддержка зависит от версии Mermaid, поставляемой с Obsidian; сравнивать только реально работающие в установленной версии.

```mermaid
quadrantChart
  title Quality vs effort
  x-axis Low effort --> High effort
  y-axis Low value --> High value
  quadrant-1 Plan
  quadrant-2 Prioritize
  quadrant-3 Skip
  quadrant-4 Review
  Tables: [0.3, 0.8]
  Mermaid: [0.8, 0.7]
```

```mermaid
xychart-beta
  title "Pages read"
  x-axis [Mon, Tue, Wed]
  y-axis "Pages" 0 --> 100
  bar [20, 50, 75]
  line [20, 50, 75]
```

```mermaid
sankey-beta
Markdown,Renderer,50
Renderer,Display,45
Renderer,Fallback,5
```

```mermaid
requirementDiagram
  requirement render_markdown {
    id: 1
    text: Render Markdown
    risk: low
    verifymethod: test
  }
  element reader {
    type: app
  }
  reader - satisfies -> render_markdown
```

```mermaid
block-beta
  columns 3
  A B C
  A --> B
  B --> C
```

```mermaid
kanban
  todo[Todo]
    task1[Markdown]
  done[Done]
    task2[Import]
```

```mermaid
architecture-beta
  group api(cloud)[API]
  service db(database)[Database] in api
  service app(server)[App] in api
  app:R -- L:db
```

## 18 — Properties, embedded queries and Bases [APP]

Проверь YAML в начале файла: отображение/скрытие метаданных, типы значений, ссылки и теги. В Obsidian зависит от настройки Properties in document.

Встроенный поиск (Core plugin Search должен быть включён):

```query
tag:#frog-parity
```

Встроенная база (Core plugin Bases должен быть включён):

```base
filters:
  and:
    - file.hasTag("frog-parity")
views:
  - type: table
    name: QA notes
    order:
      - file.name
      - note.status
      - note.rating
```

Отдельный base: ![[assets/sample.base]]

## 19 — Web embeds [APP + PROBE]

Нужен интернет. Сайты, WebView, CSP/X-Frame-Options, настройки безопасности и платформа могут блокировать встраивание. Не считать отсутствующий remote embed автоматически багом Markdown.

<iframe src="https://example.com" width="100%" height="180" title="Example domain"></iframe>

YouTube через специальный синтаксис Obsidian (внешний сервис):

![](https://www.youtube.com/watch?v=NnTvZWp5Q7o)

## 20 — Parser stress and mobile layout [CORE + PROBE]

Сочетания: **[bold link](https://example.com)**, [*italic link*](https://example.com), ==[highlighted link](https://example.com)==, ~~[struck link](https://example.com)~~, **`bold code`**, **<u>bold underline</u>**, ==$x^2$==.

- **Список с цитатой, кодом и вложениями**
  > [!tip]
  > Callout внутри списка.
  >
  > - [ ] Вложенный чекбокс.
  > - ![[assets/test.png|90]]

- Следующий пункт списка.

Длинная строка без пробелов: ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789.

Очень длинный абзац для проверки переносов на узком экране: Markdown reader должен корректно переносить длинные предложения, сохранять логические интервалы между абзацами, не обрезать выделение и не заставлять весь документ прокручиваться горизонтально из-за единственной длинной строки, таблицы, изображения или математического выражения. Проверяй это при разных размерах шрифта, в светлой и тёмной теме, при портретной и альбомной ориентации.

Mixed RTL / LTR: English — العربية 123 — українська — עברית — 42. [Unicode link label — Україна](https://example.com).

## 21 — Other Markdown dialects: negative / exploratory tests [PROBE]

Это НЕ заявленная обязательная нативная разметка Obsidian. Цель — выяснить, что реально делает установленная версия и не ломается ли следующий контент.

Definition list syntax:

Term
: Definition

Subscript H~2~O; superscript x^2^; insert ++inserted++; emoji shortcode :frog:; abbreviation HTML.

*[HTML]: HyperText Markup Language

[TOC]

::: note
Generic fenced container (not Obsidian callout syntax).
:::

Text with a Pandoc citation [@example2026].

Math alternate delimiters: \(x^2\), \[x^2\].

Literal text after probes: **THIS MUST STILL RENDER**.

## 22 — Optional community plugins [PLUGIN]

Не входят в базовый паритет. Эти блоки должны отображаться как код, если соответствующий плагин не установлен. Примеры только декларативные, без JavaScript.

Dataview:

```dataview
TABLE status, rating
FROM #frog-parity
SORT rating DESC
```

Dataview inline field: author:: Frog Reader

Tasks:

```tasks
not done
path includes Companion Note
```

Admonition:

```ad-note
title: Legacy plugin callout
This is plugin-specific.
```

## 23 — QA checklist / sources

- [ ] Properties and headings
- [ ] Typography, underline, highlights, colors and Unicode
- [ ] Paragraphs, whitespace and escapes
- [ ] Lists, task states and nested blocks
- [ ] Quotes, all callout types, folding
- [ ] Tables and horizontal overflow
- [ ] Code fences and highlighting
- [ ] Links, tags, anchors, footnotes, comments
- [ ] HTML styling, sanitization behavior and block layout
- [ ] Image formats, dimensions and relative paths
- [ ] Note embeds, PDF, audio, video
- [ ] Inline and block math
- [ ] Mermaid diagrams
- [ ] Search and Bases (optional app-level)
- [ ] Mobile layout, themes, text scaling

Official documentation used (accessed 2026-12-04):

- https://obsidian.md/help/obsidian-flavored-markdown
- https://obsidian.md/help/syntax
- https://obsidian.md/help/advanced-syntax
- https://obsidian.md/help/callouts
- https://obsidian.md/help/html
- https://obsidian.md/help/links
- https://obsidian.md/help/embeds
- https://obsidian.md/help/properties
- https://obsidian.md/help/tags
- https://obsidian.md/help/plugins/search
- https://obsidian.md/help/bases/create-base
- https://obsidian.md/help/bases/syntax
- https://obsidian.md/help/embed-web-pages
- https://obsidian.md/help/file-formats

Additional specs: https://commonmark.org/ · https://github.github.com/gfm/ · https://mermaid.js.org/intro/ · https://docs.mathjax.org/ · https://prismjs.com/.

**END OF TEST — if this is visible, earlier syntax did not swallow the rest of the document.**

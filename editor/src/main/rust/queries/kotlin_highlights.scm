; Identifiers (general fallback first)
(identifier) @variable

((identifier) @variable.builtin
  (#any-of? @variable.builtin "it" "field"))

(this_expression) @variable.builtin
(super_expression) @variable.builtin

; Package & imports
(package_header
  "package" @keyword
  (qualified_identifier) @namespace)

(import
  "import" @keyword
  (qualified_identifier) @namespace)

(import
  "as" @keyword
  (identifier) @namespace)

; Types & declarations
(user_type
  (identifier) @type)

(class_declaration
  name: (identifier) @type)

(object_declaration
  name: (identifier) @type)

(companion_object
  "companion" @keyword
  "object" @keyword
  name: (identifier)? @type)

(type_alias
  "typealias" @keyword
  type: (identifier) @type)

(type_parameter
  (identifier) @type)

(enum_entry
  (identifier) @constant)

(constructor_invocation
  (user_type
    (identifier) @constructor))

((identifier) @type.builtin
  (#any-of? @type.builtin
    "Any" "Unit" "Nothing" "Boolean" "Byte" "Short" "Int" "Long"
    "UByte" "UShort" "UInt" "ULong" "Float" "Double" "Char" "String"
    "Array" "ByteArray" "ShortArray" "IntArray" "LongArray"
    "UByteArray" "UShortArray" "UIntArray" "ULongArray"
    "FloatArray" "DoubleArray" "BooleanArray" "CharArray"
    "List" "MutableList" "Set" "MutableSet" "Map" "MutableMap"
    "Pair" "Triple" "Result" "Throwable" "Exception"))

; Properties & parameters
(class_parameter
  (identifier) @property)

(property_declaration
  (variable_declaration
    (identifier) @property))

(navigation_expression
  (identifier) @property)

(parameter
  (identifier) @variable.parameter)

; Functions & calls
(function_declaration
  name: (identifier) @function)

(call_expression
  (identifier) @function)

(call_expression
  (navigation_expression
    (identifier) @function))

((call_expression
  (identifier) @function.builtin)
  (#any-of? @function.builtin
    "println" "print" "listOf" "mutableListOf" "setOf" "mutableSetOf"
    "mapOf" "mutableMapOf" "arrayOf" "emptyList" "emptySet" "emptyMap"
    "require" "check" "error" "TODO" "run" "let" "apply" "also" "with"
    "repeat" "lazy" "remember" "mutableStateOf" "derivedStateOf"))

; Annotations & labels
(annotation
  "@" @attribute)
(annotation
  (user_type
    (identifier) @attribute))
(annotation
  (constructor_invocation
    (user_type
      (identifier) @attribute)))

(file_annotation
  "@" @attribute
  "file" @attribute
  ":" @attribute)
(file_annotation
  (user_type
    (identifier) @attribute))
(file_annotation
  (constructor_invocation
    (user_type
      (identifier) @attribute)))

(label) @label

; Comments
[
  (line_comment)
  (block_comment)
  (shebang)
] @comment

; Literals
[
  (number_literal)
  (float_literal)
] @number

((identifier) @boolean
  (#any-of? @boolean "true" "false" "null"))

[
  (string_literal)
  (multiline_string_literal)
  (character_literal)
] @string

(escape_sequence) @string.escape

(interpolation
  "$" @punctuation.special)
(interpolation
  "${" @punctuation.special
  "}" @punctuation.special)

; Keywords & modifiers
[
  (class_modifier)
  (member_modifier)
  (function_modifier)
  (property_modifier)
  (platform_modifier)
  (variance_modifier)
  (parameter_modifier)
  (visibility_modifier)
  (reification_modifier)
  (inheritance_modifier)
] @keyword

[
  "val"
  "var"
  "fun"
  "class"
  "interface"
  "object"
  "constructor"
  "init"
  "by"
  "where"
  "get"
  "set"
  "if"
  "else"
  "when"
  "for"
  "do"
  "while"
  "try"
  "catch"
  "finally"
  "throw"
  "return"
  "return@"
  "is"
  "!is"
  "in"
  "!in"
  "as"
  "as?"
  "dynamic"
] @keyword

((identifier) @keyword
  (#any-of? @keyword "break" "continue"))

; Operators & punctuation
[
  "+" "-" "*" "/" "%"
  "++" "--" "+=" "-=" "*=" "/=" "%="
  "=" "==" "===" "!=" "!=="
  "<" "<=" ">" ">="
  "&&" "||" "!"
  "?:" "?." "!!" ".." "..<" "->"
] @operator

[
  "(" ")"
  "[" "]"
  "{" "}"
  "<" ">"
] @punctuation.bracket

[
  "."
  ","
  ";"
  ":"
  "::"
] @punctuation.delimiter

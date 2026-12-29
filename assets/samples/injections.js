function loadDemoConfigs() {
    // Embedded JSON
    const config = json`{
        "editor": "Code",
        "fpsTarget": 90,
        "rainbowBrackets": true,
        "features": ["injections", "indent-guides", "rainbow"]
    }`;

    // Embedded Rust (includes nested Rust macro injection!)
    const rustSnippet = rust`
        fn greet(name: &str) -> usize {
            let items = vec![1, 2, 3];
            println!("hello {} ({})", name, items.len());
            items.iter().sum()
        }
    `;

    // Embedded Kotlin
    const kotlinSnippet = kotlin`
        fun compute(values: List<Int>): Int {
            return values.map { (it * 2) + 1 }.sum()
        }
    `;

    // Embedded Python
    const pythonSnippet = python`
        def fib(n):
            return n if n < 2 else fib(n - 1) + fib(n - 2)
    `;

    // Embedded TOML
    const tomlSnippet = toml`
        [package]
        name = "code-editor"
        version = "0.1.0"
        edition = "2024"
    `;

    // Nested brackets & blank-line indent guide check
    const nested = {
        outer: [
            ({ items: [((1 + 2) * (3 + 4))] }),

            "brackets inside strings ({[]}) are skipped",
            // brackets inside comments ({[]}) are skipped
        ],
    };

    return { config, rustSnippet, kotlinSnippet, pythonSnippet, tomlSnippet, nested };
}

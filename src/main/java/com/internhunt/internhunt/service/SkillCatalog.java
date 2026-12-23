package com.internhunt.internhunt.service;

import com.internhunt.internhunt.entity.Skill;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Shared keyword-based skill catalog and matcher. Originally lived inside
 * KeywordSkillExtractor (job-description parsing only); pulled out so
 * ResumeParsingService can match the exact same catalog against resume text
 * instead of maintaining a second copy of ~116 skill names.
 *
 * No AI, no external calls — plain word-boundary regex matching, same as
 * before. What changed: an alias/synonym layer (ALIASES below). Before
 * this, a resume that said "JS" or "K8s" or "Postgres" got literally zero
 * credit for those skills against a job requiring "JavaScript" /
 * "Kubernetes" / "PostgreSQL" — not a scoring nuance, a real false
 * negative, since the catalog only ever recognized its own exact
 * canonical spelling. Matching common real-world synonyms to the same
 * canonical skill is most of what "the matching feels smarter" actually
 * means here — no external AI call, just closing an obvious gap in what
 * text patterns map to a skill that's already in the catalog.
 */
public final class SkillCatalog
{
    private SkillCatalog() {}

    /** Canonical display name -> category. Order doesn't matter functionally. */
    public static final Map<String, Skill.Category> CATALOG = buildCatalog();

    /** Names that contain regex-boundary-unsafe characters (matched via substring instead of \b). */
    public static final Set<String> SYMBOL_NAMES = Set.of(
            "c++", "c#", ".net", "node.js", "express.js", "next.js", "vue.js", "asp.net");

    /**
     * lowercase alias -> canonical catalog name. Only includes aliases that
     * are unambiguous enough in a resume/job-description context to be
     * safe — e.g. deliberately NOT aliasing "cv" to Computer Vision, since
     * "CV" overwhelmingly means "curriculum vitae" in exactly this kind of
     * document and would flood matches with false positives.
     */
    public static final Map<String, String> ALIASES = buildAliases();

    /** lowercase name -> canonical-cased name, built once for symbol-name lookups. */
    private static final Map<String, String> LOWER_TO_CANONICAL = buildLowerToCanonical();

    /** Precompiled word-boundary patterns for all non-symbol catalog names. */
    private static final Map<String, Pattern> WORD_PATTERNS = buildWordPatterns();

    /** Precompiled word-boundary patterns for aliases, keyed the same way as WORD_PATTERNS. */
    private static final Map<String, Pattern> ALIAS_PATTERNS = buildAliasPatterns();

    /** Returns canonical-cased catalog names found in the given lowercase text. */
    public static Set<String> match(String lowerText)
    {
        Set<String> found = new LinkedHashSet<>();
        if (lowerText == null || lowerText.isBlank())
        {
            return found;
        }

        for (Map.Entry<String, Pattern> entry : WORD_PATTERNS.entrySet())
        {
            if (entry.getValue().matcher(lowerText).find())
            {
                found.add(entry.getKey());
            }
        }

        for (String symbolName : SYMBOL_NAMES)
        {
            if (lowerText.contains(symbolName))
            {
                String canonical = LOWER_TO_CANONICAL.get(symbolName);
                if (canonical != null)
                {
                    found.add(canonical);
                }
            }
        }

        for (Map.Entry<String, Pattern> entry : ALIAS_PATTERNS.entrySet())
        {
            if (entry.getValue().matcher(lowerText).find())
            {
                found.add(ALIASES.get(entry.getKey()));
            }
        }

        return found;
    }

    public static Skill.Category categoryOf(String canonicalName)
    {
        return CATALOG.getOrDefault(canonicalName, Skill.Category.tool);
    }

    // ── Catalog construction (runs once at class load) ──────────────────────

    private static Map<String, Skill.Category> buildCatalog()
    {
        Map<String, Skill.Category> m = new LinkedHashMap<>();

        putAll(m, Skill.Category.language, new String[]{
                "Java", "Python", "JavaScript", "TypeScript", "C++", "C#", "Golang",
                "Rust", "Kotlin", "Swift", "PHP", "Ruby", "Scala", "SQL", "HTML",
                "CSS", "Bash", "Shell Scripting", "Dart", "MATLAB"});

        putAll(m, Skill.Category.framework, new String[]{
                "Spring Boot", "Spring Security", "Spring MVC", "Spring Cloud", "React",
                "Angular", "Vue.js", "Next.js", "Node.js", "Express.js", "Django",
                "Flask", "FastAPI", "Hibernate", "Laravel", ".NET", "ASP.NET",
                "Tailwind CSS", "Bootstrap", "jQuery", "Redux", "GraphQL"});

        putAll(m, Skill.Category.database, new String[]{
                "MySQL", "PostgreSQL", "MongoDB", "Redis", "Oracle DB", "SQLite",
                "Cassandra", "DynamoDB", "Elasticsearch", "Firebase", "MariaDB"});

        putAll(m, Skill.Category.cloud, new String[]{
                "AWS", "Azure", "Google Cloud Platform", "Heroku", "Vercel",
                "Netlify", "DigitalOcean"});

        putAll(m, Skill.Category.devops, new String[]{
                "Docker", "Kubernetes", "Jenkins", "GitHub Actions", "CI/CD",
                "Terraform", "Ansible", "Nginx", "Apache Kafka", "RabbitMQ",
                "Grafana", "Prometheus", "Linux", "Git"});

        putAll(m, Skill.Category.tool, new String[]{
                "Postman", "JIRA", "Figma", "Maven", "Gradle", "Webpack", "Vite",
                "IntelliJ", "VS Code", "Selenium", "JUnit", "Mockito", "Swagger",
                "npm", "Playwright", "JSoup"});

        putAll(m, Skill.Category.ai_ml, new String[]{
                "Machine Learning", "Deep Learning", "TensorFlow", "PyTorch", "NLP",
                "Computer Vision", "Pandas", "NumPy", "Scikit-learn", "OpenCV",
                "LLM", "Generative AI"});

        putAll(m, Skill.Category.security, new String[]{
                "OAuth", "JWT", "OWASP", "Penetration Testing", "Cryptography", "SSL/TLS"});

        putAll(m, Skill.Category.soft_skill, new String[]{
                "Communication", "Teamwork", "Problem Solving", "Time Management",
                "Leadership", "Agile", "Scrum"});

        return Collections.unmodifiableMap(m);
    }

    private static void putAll(Map<String, Skill.Category> m, Skill.Category category, String[] names)
    {
        for (String name : names)
        {
            m.put(name, category);
        }
    }

    private static Map<String, String> buildLowerToCanonical()
    {
        Map<String, String> m = new HashMap<>();
        for (String name : CATALOG.keySet())
        {
            m.put(name.toLowerCase(), name);
        }
        return Collections.unmodifiableMap(m);
    }

    private static Map<String, String> buildAliases()
    {
        Map<String, String> a = new HashMap<>();

        // Abbreviations / alternate spellings people actually write on
        // resumes and in job descriptions. Each maps a lowercase alias to
        // one of the exact canonical names already in CATALOG above.
        a.put("js", "JavaScript");
        a.put("ts", "TypeScript");
        a.put("nodejs", "Node.js");
        a.put("node js", "Node.js");
        a.put("expressjs", "Express.js");
        a.put("express js", "Express.js");
        a.put("vuejs", "Vue.js");
        a.put("vue js", "Vue.js");
        a.put("nextjs", "Next.js");
        a.put("next js", "Next.js");
        a.put("reactjs", "React");
        a.put("react native", "React"); // distinct tech in principle, but this catalog doesn't track it separately — closer than "no match"
        a.put("cpp", "C++");
        a.put("csharp", "C#");
        a.put("c-sharp", "C#");
        a.put("dotnet", ".NET");
        a.put("dot net", ".NET");
        a.put("aspnet", "ASP.NET");
        a.put("postgres", "PostgreSQL");
        a.put("mongo", "MongoDB");
        a.put("k8s", "Kubernetes");
        a.put("gcp", "Google Cloud Platform"); // was its own catalog entry before — see class comment
        a.put("ml", "Machine Learning");
        a.put("dl", "Deep Learning");
        a.put("oauth2", "OAuth");
        a.put("oauth 2.0", "OAuth");
        a.put("golang", "Golang"); // already canonical, kept explicit so future edits don't silently drop it
        a.put("mssql", "SQL");
        a.put("sql server", "SQL");
        a.put("postgresql", "PostgreSQL"); // canonical is exact match already but keep as a safety net alias
        a.put("es6", "JavaScript");
        a.put("cicd", "CI/CD");
        a.put("ci cd", "CI/CD");

        // Deliberately NOT aliased, and why:
        //   "cv"  -> would collide with "curriculum vitae", the single most
        //            common two-letter token in a resume. Aliasing it to
        //            Computer Vision would create constant false positives
        //            in exactly the documents this extractor reads.
        //   "go"  -> too common an English word ("go live", "go to market")
        //            to safely alias to Golang; "Golang" itself is already
        //            in the catalog and unambiguous, so real Go developers
        //            still get matched when they write "Golang".
        //   "ai"  -> too broad/ambiguous on its own; "Generative AI" and
        //            "LLM" are already specific enough catalog entries.
        return Collections.unmodifiableMap(a);
    }

    private static Map<String, Pattern> buildAliasPatterns()
    {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String alias : ALIASES.keySet())
        {
            patterns.put(alias, Pattern.compile("\\b" + Pattern.quote(alias) + "\\b"));
        }
        return patterns;
    }

    private static Map<String, Pattern> buildWordPatterns()
    {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String name : CATALOG.keySet())
        {
            if (SYMBOL_NAMES.contains(name.toLowerCase()))
            {
                continue; // handled via substring match instead — see SYMBOL_NAMES
            }
            patterns.put(name, Pattern.compile("\\b" + Pattern.quote(name.toLowerCase()) + "\\b"));
        }
        return patterns;
    }
}

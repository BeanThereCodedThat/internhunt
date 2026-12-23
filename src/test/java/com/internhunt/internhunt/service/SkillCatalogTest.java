package com.internhunt.internhunt.service;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers the alias/synonym layer added to SkillCatalog — before this,
 * common real-world spellings ("JS", "K8s", "Postgres", "GCP") silently
 * failed to match their canonical catalog entry, which meant a resume or
 * job description using those words got zero credit for a skill it
 * obviously named. These tests exist specifically to catch a regression
 * on that fix, not to exhaustively test the whole catalog.
 */
class SkillCatalogTest
{
    @Test
    void abbreviationsResolveToTheCanonicalSkillName()
    {
        assertTrue(SkillCatalog.match("experience with js and node").contains("JavaScript"));
        assertTrue(SkillCatalog.match("k8s and docker in production").contains("Kubernetes"));
        assertTrue(SkillCatalog.match("postgres for the main database").contains("PostgreSQL"));
        assertTrue(SkillCatalog.match("built on gcp using cloud functions").contains("Google Cloud Platform"));
        assertTrue(SkillCatalog.match("comfortable with ts and react").contains("TypeScript"));
    }

    @Test
    void concatenatedFrameworkNamesStillMatch()
    {
        // The bare canonical names ("Node.js", "Vue.js") require the dot to
        // match via the symbol-substring path — "nodejs"/"vuejs" without
        // the dot needed the alias layer specifically.
        assertTrue(SkillCatalog.match("built apis with nodejs and expressjs").contains("Node.js"));
        assertTrue(SkillCatalog.match("built apis with nodejs and expressjs").contains("Express.js"));
        assertTrue(SkillCatalog.match("frontend in vuejs").contains("Vue.js"));
        assertTrue(SkillCatalog.match("frontend in nextjs").contains("Next.js"));
    }

    @Test
    void exactCanonicalNamesStillMatchDirectly()
    {
        // The alias layer is additive — confirm it didn't break the
        // original direct-match behavior for the canonical spelling itself.
        assertTrue(SkillCatalog.match("5 years of java and python").contains("Java"));
        assertTrue(SkillCatalog.match("5 years of java and python").contains("Python"));
        assertTrue(SkillCatalog.match("uses c++ and c#").contains("C++"));
        assertTrue(SkillCatalog.match("uses c++ and c#").contains("C#"));
    }

    @Test
    void cvIsDeliberatelyNotAliasedToComputerVision()
    {
        // "CV" in a resume overwhelmingly means "curriculum vitae" — see
        // SkillCatalog's class comment. This must not silently start
        // matching Computer Vision just because someone writes "see CV
        // attached" or "my CV is below".
        Set<String> found = SkillCatalog.match("please find my cv attached below");
        assertFalse(found.contains("Computer Vision"));
    }

    @Test
    void gcpNoLongerExistsAsASeparateCatalogEntryFromGoogleCloudPlatform()
    {
        // Regression guard for the GCP/Google Cloud Platform consolidation —
        // both spellings must resolve to the exact same canonical name so a
        // user who wrote one and a job that wrote the other can actually match.
        assertEquals(Set.of("Google Cloud Platform"), SkillCatalog.match("deployed on gcp"));
        assertEquals(Set.of("Google Cloud Platform"), SkillCatalog.match("deployed on google cloud platform"));
        assertFalse(SkillCatalog.CATALOG.containsKey("GCP"), "GCP should be an alias now, not its own catalog entry");
    }

    @Test
    void doesNotMatchUnrelatedTextAsASkill()
    {
        Set<String> found = SkillCatalog.match("we went to go get coffee and talked about our goals");
        assertFalse(found.contains("Golang"));
    }
}

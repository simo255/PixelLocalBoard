package com.akshaykadam.pixelboard.extension.writingtools;

import org.junit.Assert;
import org.junit.Test;

public final class ProofreadOutputValidatorTest {

    @Test
    public void plainTextIsReturnedUnchanged() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize("Bonjour le monde.", "Bonjour le monde."));
    }

    @Test
    public void sanitizeNeverInventsGrammarCorrections() {
        Assert.assertEquals("sa va tres bien",
                ProofreadOutputValidator.sanitize("sa va tres bien", "sa va tr\u00e8s bien"));
    }

    @Test
    public void surroundingWhitespaceIsTrimmedButInternalLineBreaksAreKept() {
        Assert.assertEquals("Premi\u00e8re ligne.\nDeuxi\u00e8me ligne.",
                ProofreadOutputValidator.sanitize(
                        "  \n Premi\u00e8re ligne.\nDeuxi\u00e8me ligne. \n ",
                        "Premi\u00e8re ligne.\nDeuxi\u00e8me ligne."));
    }

    @Test
    public void codeFencesAreRemoved() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "```\nBonjour le monde.\n```", "Bonjour le monde."));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "```text\nBonjour le monde.\n```", "Bonjour le monde."));
    }

    @Test
    public void surroundingStraightQuotesAreRemoved() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "\"Bonjour le monde.\"", "Bonjour le monde."));
        Assert.assertEquals("C'est bien.",
                ProofreadOutputValidator.sanitize("'C'est bien.'", "C'est bien."));
    }

    @Test
    public void surroundingCurlyQuotesAndGuillemetsAreRemoved() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "\u201CBonjour le monde.\u201D", "Bonjour le monde."));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "\u00AB Bonjour le monde. \u00BB", "Bonjour le monde."));
    }

    @Test
    public void frenchCorrectionPrefixIsRemovedCaseInsensitively() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Texte corrig\u00e9 : Bonjour le monde.", "Bonjour le monde."));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "TEXTE CORRIG\u00c9: Bonjour le monde.", "Bonjour le monde."));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Correction : Bonjour le monde.", "Bonjour le monde."));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Corrig\u00e9 : Bonjour le monde.", "Bonjour le monde."));
    }

    @Test
    public void englishCorrectionPrefixIsRemoved() {
        Assert.assertEquals("Hello world.",
                ProofreadOutputValidator.sanitize(
                        "Proofread: Hello world.", "Hello world."));
        Assert.assertEquals("Hello world.",
                ProofreadOutputValidator.sanitize(
                        "corrected text: Hello world.", "Hello world."));
    }

    @Test
    public void fencesQuotesAndPrefixAreUnwrappedTogether() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "```\nTexte corrig\u00e9 : \"Bonjour le monde.\"\n```",
                        "Bonjour le monde."));
    }

    @Test
    public void explanationOutputFallsBackToTrimmedOriginal() {
        String original = "  Bonjour le monde.  ";
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Here is the corrected text: Bonjour le monde.", original));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Voici le texte corrig\u00e9 : Bonjour le monde.", original));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Note: j'ai corrig\u00e9 l'orthographe.\nBonjour le monde.", original));
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Explanation: I fixed the spelling.\nBonjour le monde.", original));
    }

    @Test
    public void markdownFenceInsideBodyFallsBackToOriginal() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize(
                        "Bonjour le monde.\n```\nexplanation\n```", "Bonjour le monde."));
    }

    @Test
    public void outputLongerThanThreeTimesOriginalPlusFortyFallsBackToOriginal() {
        String original = "Bonjour.";
        StringBuilder longOutput = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            longOutput.append("Bonjour. ");
        }
        Assert.assertTrue(longOutput.length() > original.length() * 3 + 40);
        Assert.assertEquals(original,
                ProofreadOutputValidator.sanitize(longOutput.toString(), original));
    }

    @Test
    public void nullAndEmptyInputsAreHandled() {
        Assert.assertEquals("Bonjour.", ProofreadOutputValidator.sanitize(null, "Bonjour."));
        Assert.assertEquals("Bonjour.", ProofreadOutputValidator.sanitize("", "Bonjour."));
        Assert.assertEquals("Bonjour.", ProofreadOutputValidator.sanitize("   ", "Bonjour."));
        Assert.assertEquals("", ProofreadOutputValidator.sanitize(null, null));
        Assert.assertEquals("", ProofreadOutputValidator.sanitize("   ", "   "));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("Bonjour.", null));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("  Bonjour.  ", ""));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize(
                        "Here is the corrected text: Bonjour.", ""));
        Assert.assertEquals("",
                ProofreadOutputValidator.sanitize("Note: rien \u00e0 corriger.", ""));
    }

    @Test
    public void looksLikeExplanationDetectsMetaText() {
        String original = "Bonjour le monde.";
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Here is the corrected text: Bonjour le monde.", original));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Voici le texte corrig\u00e9 : Bonjour le monde.", original));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Correction: Bonjour le monde.", original));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Note: nothing else changed.", original));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Explanation: I fixed the verb.", original));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "```\nBonjour le monde.\n```", original));
    }

    @Test
    public void looksLikeExplanationRejectsLongOutputWithoutSharedWords() {
        StringBuilder longOutput = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            longOutput.append("lorem ipsum dolor sit amet ");
        }
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                longOutput.toString(), "Bonjour le monde."));
    }

    @Test
    public void looksLikeExplanationIsFalseForPlainCorrectedText() {
        String original = "Bonjour le monde.";
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Bonjour le monde.", original));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Bonjour, le monde !", original));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(null, original));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation("   ", original));
    }

    @Test
    public void quotesInsideTextAreNotStripped() {
        Assert.assertEquals("\"Bonjour\" et \"salut\"",
                ProofreadOutputValidator.sanitize(
                        "\"Bonjour\" et \"salut\"", "\"Bonjour\" et \"salut\""));
    }

    @Test
    public void unchangedEchoIsReturnedAsIs() {
        Assert.assertEquals("Bonjour le monde.",
                ProofreadOutputValidator.sanitize("Bonjour le monde.", "Bonjour le monde."));
    }

    @Test
    public void prefixOnlyOutputFallsBackToOriginal() {
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("Texte corrig\u00e9 :", "Bonjour."));
    }

    @Test
    public void legitimateSentenceStartingWithVoiciIsKept() {
        Assert.assertEquals("Voici ma maison.",
                ProofreadOutputValidator.sanitize("Voici ma maison.", "Voici ma maison"));
        Assert.assertEquals("Voici ma maison.",
                ProofreadOutputValidator.sanitize("Voici ma maison.", "Voici ma maison."));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Voici ma maison.", "Voici ma maison"));
    }

    @Test
    public void legitimateSentenceStartingWithHereIsIsKept() {
        Assert.assertEquals("Here is my plan.",
                ProofreadOutputValidator.sanitize("Here is my plan.", "Here is my plan"));
        Assert.assertEquals("Here is my plan.",
                ProofreadOutputValidator.sanitize("Here is my plan.", "Here is my plan."));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Here is my plan.", "Here is my plan"));
    }

    @Test
    public void englishLeadInBodyIsExtracted() {
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Here is the corrected text:\nLes enfants jouent.",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Here's the proofread version:\nLes enfants jouent.",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Here is the corrected text.\nLes enfants jouent.",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Sure, here is the corrected text:\nLes enfants jouent.",
                        "Les enfant joue."));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Here is the corrected text:\nLes enfants jouent.", "Les enfant joue."));
    }

    @Test
    public void frenchLeadInBodyIsExtracted() {
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Voici le texte corrig\u00e9 :\nLes enfants jouent.",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Voici le texte corrig\u00e9 : \u00ab Les enfants jouent. \u00bb",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Bien s\u00fbr, voici le texte corrig\u00e9 : Les enfants jouent.",
                        "Les enfant joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Voici : Les enfants jouent.", "Les enfant joue."));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Voici le texte corrig\u00e9 : Les enfants jouent.", "Les enfant joue."));
    }

    @Test
    public void metaLeadInWithoutBodyFallsBackToOriginal() {
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Here is the corrected text:", "Les enfants jouent."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Voici le texte corrig\u00e9 :", "Les enfants jouent."));
    }

    @Test
    public void trailingNoteLineIsStripped() {
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Les enfants jouent.\nNote: j'ai corrig\u00e9 l'accord des verbes.",
                        "Les enfants joue."));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "Les enfants jouent.\n\nExplication : accord du verbe.\nRemarque : rien d'autre.",
                        "Les enfants joue."));
        Assert.assertEquals("Voici ma maison.",
                ProofreadOutputValidator.sanitize(
                        "Voici ma maison.\nNote: j'ai corrig\u00e9 la ponctuation.",
                        "Voici ma maison"));
        Assert.assertTrue(ProofreadOutputValidator.looksLikeExplanation(
                "Les enfants jouent.\nNote: j'ai corrig\u00e9 l'accord.", "Les enfants joue."));
    }

    @Test
    public void trailingNoteLineThatBelongsToOriginalIsKept() {
        String original = "Les enfants jouent.\nNote: \u00e0 retenir.";
        Assert.assertEquals(original,
                ProofreadOutputValidator.sanitize(original, original));
    }

    @Test
    public void noteOnlyOutputFallsBackToOriginal() {
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("Note: rien \u00e0 corriger.", "Bonjour."));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize(
                        "Explanation: I fixed the verb.", "Bonjour."));
    }

    @Test
    public void noteLineBetweenTextLinesFallsBackToOriginal() {
        Assert.assertEquals("Bonjour.\nAu revoir.",
                ProofreadOutputValidator.sanitize(
                        "Bonjour.\nNote: j'ai corrig\u00e9.\nAu revoir.",
                        "Bonjour.\nAu revoir."));
    }

    @Test
    public void leadInThatIsPartOfOriginalIsNotExtracted() {
        String original = "Voici le texte corrig\u00e9 : Les enfants jouent.";
        Assert.assertEquals(original,
                ProofreadOutputValidator.sanitize(original, original));
    }

    @Test
    public void apostropheElisionIsNotStripped() {
        Assert.assertEquals("'Cause I said so",
                ProofreadOutputValidator.sanitize("'Cause I said so", "'Cause I said so"));
        Assert.assertEquals("'Cause I said so'",
                ProofreadOutputValidator.sanitize("'Cause I said so'", "'Cause I said so"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "'Cause I said so", "'Cause I said so"));
        Assert.assertEquals("Les enfants jouent.",
                ProofreadOutputValidator.sanitize(
                        "'Les enfants jouent.'", "Les enfant joue."));
    }

    @Test
    public void labelStartingOriginalIsNotStripped() {
        Assert.assertEquals("I fixed the bug.",
                ProofreadOutputValidator.sanitize("I fixed the bug.", "i fixed the bug"));
        Assert.assertEquals("J'ai corrig\u00e9 la phrase.",
                ProofreadOutputValidator.sanitize(
                        "J'ai corrig\u00e9 la phrase.", "j'ai corrige la phrase"));
        Assert.assertEquals("Note : je suis all\u00e9 \u00e0 Paris.",
                ProofreadOutputValidator.sanitize(
                        "Note : je suis all\u00e9 \u00e0 Paris.", "Note: je suis alle a Paris"));
        Assert.assertEquals("Correction: the answer is 4.",
                ProofreadOutputValidator.sanitize(
                        "Correction: the answer is 4.", "correction: the answer is 4"));
        Assert.assertEquals("I have corrected the text.",
                ProofreadOutputValidator.sanitize(
                        "I have corrected the text.", "i have corrected the text"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "I fixed the bug.", "i fixed the bug"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "J'ai corrig\u00e9 la phrase.", "j'ai corrige la phrase"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Note : je suis all\u00e9 \u00e0 Paris.", "Note: je suis alle a Paris"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "Correction: the answer is 4.", "correction: the answer is 4"));
        Assert.assertFalse(ProofreadOutputValidator.looksLikeExplanation(
                "I have corrected the text.", "i have corrected the text"));
    }

    @Test
    public void emptyResultFallsBackToTrimmedOriginal() {
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize(null, "  Bonjour.  "));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("   ", "  Bonjour.  "));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize("Texte corrig\u00e9 :", "  Bonjour.  "));
        Assert.assertEquals("Bonjour.",
                ProofreadOutputValidator.sanitize(
                        "Note: rien \u00e0 corriger.", "  Bonjour.  "));
        Assert.assertEquals("",
                ProofreadOutputValidator.sanitize("Note: rien \u00e0 corriger.", ""));
        Assert.assertEquals("",
                ProofreadOutputValidator.sanitize(null, null));
    }
}

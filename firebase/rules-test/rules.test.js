/**
 * Tests des règles de sécurité Firestore, exécutés contre l'émulateur.
 *
 * Ce fichier vérifie ce qu'un client MALVEILLANT peut faire, pas ce que
 * l'application fait. Une règle trop permissive ne provoque aucune erreur
 * visible : elle se contente d'autoriser, un jour, quelqu'un d'autre.
 */
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { after, before, beforeEach, describe, it } from 'node:test';
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from '@firebase/rules-unit-testing';
import {
  collection, deleteDoc, doc, getDoc, getDocs, setDoc, updateDoc,
} from 'firebase/firestore';

const FAMILY_A = 'family-a';
const FAMILY_B = 'family-b';
const ALICE = 'uid-alice';   // propriétaire de la famille A
const BOB = 'uid-bob';       // membre de la famille A
const MALLORY = 'uid-mallory'; // propriétaire de la famille B — l'intrus

const VALID_KEY_MATERIAL = {
  saltBase64: 'AAAAAAAAAAAAAAAAAAAAAA',
  iterations: 600000,
  verifier: 'v1.aaaa.bbbb',
};

let testEnv;

const asAlice = () => testEnv.authenticatedContext(ALICE).firestore();
const asBob = () => testEnv.authenticatedContext(BOB).firestore();
const asMallory = () => testEnv.authenticatedContext(MALLORY).firestore();
const asStranger = () => testEnv.unauthenticatedContext().firestore();

function card(familyId, updatedBy, version = 1) {
  return {
    familyId,
    merchantName: 'Carrefour',
    version,
    updatedBy,
    updatedAt: new Date(),
    // Déjà chiffré par la clé familiale : le serveur ne voit que ceci.
    encryptedCardNumber: 'v1.nonce.ciphertext',
  };
}

function transaction(familyId, cardId, recordedBy) {
  return {
    familyId,
    giftCardId: cardId,
    recordedBy,
    previousBalanceMinor: 5000,
    newBalanceMinor: 3000,
    currency: 'EUR',
    type: 'USAGE',
    occurredAt: new Date(),
  };
}

before(async () => {
  testEnv = await initializeTestEnvironment({
    projectId: 'demo-corner',
    firestore: {
      // Résolu depuis l'emplacement du fichier de test, pas depuis le
      // répertoire courant : l'émulateur impose de lancer la commande
      // depuis la racine du projet Firebase.
      rules: readFileSync(fileURLToPath(new URL('../firestore.rules', import.meta.url)), 'utf8'),
      host: '127.0.0.1',
      port: 8080,
    },
  });
});

after(async () => { await testEnv?.cleanup(); });

beforeEach(async () => {
  await testEnv.clearFirestore();
  // État initial posé sans règles : deux familles distinctes et peuplées.
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, 'families', FAMILY_A), {
      name: 'Famille A', createdBy: ALICE, keyMaterial: VALID_KEY_MATERIAL,
    });
    await setDoc(doc(db, 'families', FAMILY_A, 'members', ALICE), { role: 'owner', displayName: 'Alice' });
    await setDoc(doc(db, 'families', FAMILY_A, 'members', BOB), { role: 'member', displayName: 'Bob' });
    await setDoc(doc(db, 'families', FAMILY_A, 'cards', 'card-a'), card(FAMILY_A, ALICE, 3));
    await setDoc(
      doc(db, 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-1'),
      transaction(FAMILY_A, 'card-a', ALICE),
    );

    await setDoc(doc(db, 'families', FAMILY_B), {
      name: 'Famille B', createdBy: MALLORY, keyMaterial: VALID_KEY_MATERIAL,
    });
    await setDoc(doc(db, 'families', FAMILY_B, 'members', MALLORY), { role: 'owner', displayName: 'Mallory' });
    await setDoc(doc(db, 'families', FAMILY_B, 'cards', 'card-b'), card(FAMILY_B, MALLORY, 1));
  });
});

// =============================================================================
describe('Cloisonnement entre familles', () => {
// =============================================================================

  it("un membre d'une autre famille ne peut pas lire une carte", async () => {
    await assertFails(getDoc(doc(asMallory(), 'families', FAMILY_A, 'cards', 'card-a')));
  });

  it("un membre d'une autre famille ne peut pas lister les cartes", async () => {
    await assertFails(getDocs(collection(asMallory(), 'families', FAMILY_A, 'cards')));
  });

  it("un membre d'une autre famille ne peut pas lire le journal", async () => {
    await assertFails(
      getDocs(collection(asMallory(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions')),
    );
  });

  it("un membre d'une autre famille ne peut pas lire la liste des membres", async () => {
    await assertFails(getDocs(collection(asMallory(), 'families', FAMILY_A, 'members')));
  });

  it("un membre d'une autre famille ne peut pas écrire une carte", async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'cards', 'intrus'), card(FAMILY_A, MALLORY)),
    );
  });

  it("un membre d'une autre famille ne peut pas s'inscrire comme membre", async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), { role: 'member' }),
    );
  });

  it('un membre légitime lit bien sa propre famille', async () => {
    await assertSucceeds(getDoc(doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a')));
  });
});

// =============================================================================
describe('Accès non authentifié', () => {
// =============================================================================

  it('aucune lecture de carte sans compte', async () => {
    await assertFails(getDoc(doc(asStranger(), 'families', FAMILY_A, 'cards', 'card-a')));
  });

  it('aucune écriture sans compte', async () => {
    await assertFails(
      setDoc(doc(asStranger(), 'families', FAMILY_A, 'cards', 'x'), card(FAMILY_A, 'anon')),
    );
  });

  it('aucune lecture de famille sans compte', async () => {
    await assertFails(getDoc(doc(asStranger(), 'families', FAMILY_A)));
  });
});

// =============================================================================
describe('Journal des transactions — inaltérable', () => {
// =============================================================================

  it('un membre peut ajouter une transaction', async () => {
    await assertSucceeds(
      setDoc(
        doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-2'),
        transaction(FAMILY_A, 'card-a', BOB),
      ),
    );
  });

  it('personne ne peut modifier une transaction existante', async () => {
    await assertFails(
      updateDoc(
        doc(asAlice(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-1'),
        { newBalanceMinor: 999999 },
      ),
    );
  });

  it('personne ne peut supprimer une transaction', async () => {
    await assertFails(
      deleteDoc(doc(asAlice(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-1')),
    );
  });

  it("une transaction ne peut pas être attribuée à quelqu'un d'autre", async () => {
    await assertFails(
      setDoc(
        doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-3'),
        transaction(FAMILY_A, 'card-a', ALICE),
      ),
    );
  });

  it('une transaction ne peut pas désigner une carte différente de son parent', async () => {
    await assertFails(
      setDoc(
        doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a', 'transactions', 'tx-4'),
        transaction(FAMILY_A, 'card-autre', BOB),
      ),
    );
  });
});

// =============================================================================
describe('Version monotone — pas d\'écrasement par une copie périmée', () => {
// =============================================================================

  it('une version supérieure est acceptée', async () => {
    await assertSucceeds(
      setDoc(doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a'), card(FAMILY_A, BOB, 4)),
    );
  });

  it('une version inférieure est refusée', async () => {
    await assertFails(
      setDoc(doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a'), card(FAMILY_A, BOB, 2)),
    );
  });

  it('une version identique est refusée', async () => {
    await assertFails(
      setDoc(doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a'), card(FAMILY_A, BOB, 3)),
    );
  });

  it('une carte ne peut pas être déplacée vers une autre famille', async () => {
    await assertFails(
      setDoc(doc(asBob(), 'families', FAMILY_A, 'cards', 'card-a'), card(FAMILY_B, BOB, 4)),
    );
  });

  it('une carte ne peut pas être supprimée définitivement', async () => {
    await assertFails(deleteDoc(doc(asAlice(), 'families', FAMILY_A, 'cards', 'card-a')));
  });
});

// =============================================================================
describe('Invitations', () => {
// =============================================================================

  const CODE = 'c3f1a9d47b2e8605c3f1a9d47b2e8605';

  async function seedInvite(familyId = FAMILY_A, hoursValid = 24) {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(), 'invites', CODE), {
        familyId,
        createdBy: ALICE,
        expiresAt: new Date(Date.now() + hoursValid * 3600_000),
      });
    });
  }

  it('la collection des invitations ne peut pas être énumérée', async () => {
    await seedInvite();
    // Règle la plus importante du fichier : sans elle, n'importe quel compte
    // parcourrait la collection et rejoindrait n'importe quelle famille.
    await assertFails(getDocs(collection(asMallory(), 'invites')));
  });

  it('un code connu peut être lu par un invité', async () => {
    await seedInvite();
    await assertSucceeds(getDoc(doc(asMallory(), 'invites', CODE)));
  });

  it('un code valide permet de rejoindre la famille désignée', async () => {
    await seedInvite();
    await assertSucceeds(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), {
        role: 'member', displayName: 'Mallory', inviteCode: CODE,
      }),
    );
  });

  it("un code valide ne donne pas accès à une AUTRE famille", async () => {
    await seedInvite(FAMILY_B);
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), {
        role: 'member', displayName: 'Mallory', inviteCode: CODE,
      }),
    );
  });

  it('un code expiré ne permet pas de rejoindre', async () => {
    await seedInvite(FAMILY_A, -1);
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), {
        role: 'member', displayName: 'Mallory', inviteCode: CODE,
      }),
    );
  });

  it('un code inventé ne permet pas de rejoindre', async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), {
        role: 'member', displayName: 'Mallory', inviteCode: 'code-invente',
      }),
    );
  });

  it("sans code, on ne rejoint pas", async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', FAMILY_A, 'members', MALLORY), {
        role: 'member', displayName: 'Mallory',
      }),
    );
  });

  it("un non-membre ne peut pas créer d'invitation pour une famille", async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'invites', 'nouveau-code'), {
        familyId: FAMILY_A,
        createdBy: MALLORY,
        expiresAt: new Date(Date.now() + 3600_000),
      }),
    );
  });

  it('un membre peut créer une invitation pour sa famille', async () => {
    await assertSucceeds(
      setDoc(doc(asBob(), 'invites', 'nouveau-code'), {
        familyId: FAMILY_A,
        createdBy: BOB,
        expiresAt: new Date(Date.now() + 3600_000),
      }),
    );
  });

  it("une invitation valable plus de 7 jours est refusée", async () => {
    await assertFails(
      setDoc(doc(asBob(), 'invites', 'code-eternel'), {
        familyId: FAMILY_A,
        createdBy: BOB,
        expiresAt: new Date(Date.now() + 30 * 24 * 3600_000),
      }),
    );
  });
});

// =============================================================================
describe('Rôles et matériel de clé', () => {
// =============================================================================

  it('un membre ne peut pas se promouvoir propriétaire', async () => {
    await assertFails(
      updateDoc(doc(asBob(), 'families', FAMILY_A, 'members', BOB), { role: 'owner' }),
    );
  });

  it("un membre ne peut pas renommer quelqu'un d'autre", async () => {
    await assertFails(
      updateDoc(doc(asBob(), 'families', FAMILY_A, 'members', ALICE), { displayName: 'pirate' }),
    );
  });

  it('un membre peut changer son propre nom affiché', async () => {
    await assertSucceeds(
      updateDoc(doc(asBob(), 'families', FAMILY_A, 'members', BOB), {
        role: 'member', displayName: 'Bob B.',
      }),
    );
  });

  it('le propriétaire ne peut pas être retiré', async () => {
    await assertFails(deleteDoc(doc(asAlice(), 'families', FAMILY_A, 'members', ALICE)));
  });

  it('un membre peut quitter la famille', async () => {
    await assertSucceeds(deleteDoc(doc(asBob(), 'families', FAMILY_A, 'members', BOB)));
  });

  it('le matériel de clé est immuable', async () => {
    // Le modifier rendrait illisible tout ce que la famille a déjà chiffré.
    await assertFails(
      updateDoc(doc(asAlice(), 'families', FAMILY_A), {
        keyMaterial: { ...VALID_KEY_MATERIAL, iterations: 1 },
      }),
    );
  });

  it('une famille ne peut pas être créée avec des paramètres de clé affaiblis', async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', 'family-c'), {
        name: 'C', createdBy: MALLORY,
        keyMaterial: { ...VALID_KEY_MATERIAL, iterations: 10 },
      }),
    );
  });

  it("une famille ne peut pas être créée au nom de quelqu'un d'autre", async () => {
    await assertFails(
      setDoc(doc(asMallory(), 'families', 'family-d'), {
        name: 'D', createdBy: ALICE, keyMaterial: VALID_KEY_MATERIAL,
      }),
    );
  });

  it('une famille peut être créée normalement', async () => {
    await assertSucceeds(
      setDoc(doc(asMallory(), 'families', 'family-e'), {
        name: 'E', createdBy: MALLORY, keyMaterial: VALID_KEY_MATERIAL,
      }),
    );
  });
});

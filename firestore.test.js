const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = 'gen-lang-client-0711632078';

function validProfile(uid, overrides = {}) {
  const now = new Date(Date.now() - 5000);
  return {
    userId: uid,
    fullName: 'Alex Builder',
    email: 'alex@example.com',
    countryIso: 'US',
    countryFlag: '🇺🇸',
    countryDialCode: '+1',
    phoneNumber: '5550192834',
    preferredCurrency: 'USD',
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

describe('BuildLedger Firestore Security Rules', () => {
  let testEnv;

  before(async () => {
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: '127.0.0.1',
        port: 8085,
        rules: fs.readFileSync('firestore.rules', 'utf8'),
      },
    });
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  it('denies unauthenticated read and write to user profiles', async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(anonDb.collection('users').doc('alice').get());
    await assertFails(anonDb.collection('users').doc('alice').set(validProfile('alice')));
  });

  it('allows owner to create, read, update, and delete own profile', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const profileRef = aliceDb.collection('users').doc('alice');
    const created = validProfile('alice');

    await assertSucceeds(profileRef.set(created));
    await assertSucceeds(profileRef.get());

    await assertSucceeds(
      profileRef.update({
        preferredCurrency: 'INR',
        countryIso: 'IN',
        countryFlag: '🇮🇳',
        countryDialCode: '+91',
        phoneNumber: '9876543210',
        updatedAt: new Date(Date.now() - 1000),
      })
    );

    await assertSucceeds(profileRef.delete());
  });

  it('prevents cross-user PII read, write, and collection listing', async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await ctx.firestore().collection('users').doc('alice').set(validProfile('alice'));
    });

    const bobDb = testEnv.authenticatedContext('bob').firestore();
    await assertFails(bobDb.collection('users').doc('alice').get());
    await assertFails(bobDb.collection('users').get());
    await assertFails(bobDb.collection('users').doc('alice').update({ fullName: 'Hacked' }));
    await assertFails(bobDb.collection('users').doc('alice').delete());
  });

  it('rejects ghost fields, oversized strings, and future timestamps', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const profileRef = aliceDb.collection('users').doc('alice');

    await assertFails(profileRef.set(validProfile('alice', { role: 'admin' })));
    await assertFails(profileRef.set(validProfile('alice', { fullName: 'A'.repeat(101) })));
    await assertFails(
      profileRef.set(
        validProfile('alice', {
          createdAt: new Date(Date.now() + 60 * 60 * 1000),
        })
      )
    );
  });

  it('enforces immutability of userId and createdAt on update', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const profileRef = aliceDb.collection('users').doc('alice');
    await assertSucceeds(profileRef.set(validProfile('alice')));

    await assertFails(
      profileRef.update({
        createdAt: new Date(Date.now() - 100000),
        updatedAt: new Date(Date.now() - 1000),
      })
    );
    await assertFails(
      profileRef.update({
        userId: 'bob',
        updatedAt: new Date(Date.now() - 1000),
      })
    );
  });

  it('denies access to unknown collections via catch-all', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    await assertFails(aliceDb.collection('secrets').doc('doc1').set({ data: 'nope' }));
  });
});

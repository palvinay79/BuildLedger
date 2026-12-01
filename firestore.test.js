const { initializeTestEnvironment, assertFails, assertSucceeds } = require('@firebase/rules-unit-testing');
const { describe, it, before, after, beforeEach } = require('node:test');
const fs = require('node:fs');

const PROJECT_ID = process.env.GCP_PROJECT || 'demo-no-project';
const [EMULATOR_HOST, EMULATOR_PORT_STR] = (process.env.FIRESTORE_EMULATOR_HOST || '127.0.0.1:8085').split(':');
const EMULATOR_PORT = parseInt(EMULATOR_PORT_STR, 10);

function pastDate(msAgo = 5000) {
  return new Date(Date.now() - msAgo);
}

function validProfile(uid, overrides = {}) {
  const now = pastDate();
  return {
    userId: uid,
    fullName: 'Alex Builder',
    email: 'alex@example.com',
    countryIso: 'IN',
    countryFlag: '🇮🇳',
    countryDialCode: '+91',
    phoneNumber: '9876543210',
    preferredCurrency: 'INR',
    preferredMeasurementUnit: 'FEET',
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validProject(syncId = 'proj-001', overrides = {}) {
  const now = pastDate();
  return {
    syncId,
    name: 'Sunrise Villa',
    projectType: 'Residential',
    address: 'Plot 12, Sector 5',
    clientName: 'Ramesh Rao',
    contactNumber: '9876543210',
    startDateMillis: 1735689600000,
    expectedCompletionDateMillis: 1767225600000,
    estimatedBudget: 2500000,
    currencyCode: 'INR',
    description: '2-floor residential build',
    archived: false,
    clientCreatedAt: 1735689600000,
    clientUpdatedAt: 1735689600000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validExpense(syncId = 'exp-001', projectSyncId = 'proj-001', overrides = {}) {
  const now = pastDate();
  return {
    syncId,
    projectSyncId,
    categoryName: 'Cement',
    supplierName: 'Shree Traders',
    supplierContact: '9800000001',
    referenceNumber: 'INV-101',
    expenseDateMillis: 1735776000000,
    title: 'Cement (50 Bags)',
    description: 'OPC 53 Grade',
    subtotal: 20000,
    discount: 0,
    taxPercentage: 0,
    taxAmount: 0,
    transportationCharges: 500,
    totalAmount: 20500,
    paidAmount: 20500,
    paymentMethod: 'UPI',
    paymentStatus: 'PAID',
    notes: 'Delivered to site',
    items: [
      {
        itemName: 'OPC 53 Cement',
        description: '50kg bags',
        quantity: 50,
        unit: 'Bags',
        ratePerUnit: 400,
        lineTotal: 20000,
      },
    ],
    clientCreatedAt: 1735776000000,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMaterial(docId = 'mat_proj-001_cement', projectSyncId = 'proj-001', overrides = {}) {
  const now = pastDate();
  return {
    docId,
    projectSyncId,
    name: 'Cement',
    unit: 'Bags',
    iconKey: 'cement',
    lowStockThreshold: 20,
    defaultSupplier: 'Shree Traders',
    lastUnitPrice: 400,
    clientCreatedAt: 1735776000000,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMaterialTx(docId = 'mtx_1', projectSyncId = 'proj-001', materialDocId = 'mat_proj-001_cement', overrides = {}) {
  const now = pastDate();
  return {
    docId,
    projectSyncId,
    materialDocId,
    type: 'PURCHASE',
    quantity: 50,
    unitPrice: 400,
    totalCost: 20000,
    supplierName: 'Shree Traders',
    transactionDateMillis: 1735776000000,
    notes: 'Initial stock',
    clientCreatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validWorker(docId = 'wrk_1', projectSyncId = 'proj-001', overrides = {}) {
  const now = pastDate();
  return {
    docId,
    projectSyncId,
    name: 'Suresh Mason',
    phone: '9988776655',
    trade: 'Mason',
    roleType: 'WORKER',
    payType: 'DAILY_WAGE',
    rate: 850,
    active: true,
    notes: 'Head mason',
    clientCreatedAt: 1735776000000,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validAttendance(docId = 'att_wrk_1_20250102', projectSyncId = 'proj-001', workerDocId = 'wrk_1', overrides = {}) {
  const now = pastDate();
  return {
    docId,
    projectSyncId,
    workerDocId,
    dateKey: '20250102',
    dateMillis: 1735776000000,
    status: 'PRESENT',
    dayWeight: 1.0,
    overtimeBonus: 150,
    notes: 'Full day + 1h OT',
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validWorkerPayment(docId = 'wpy_1', projectSyncId = 'proj-001', workerDocId = 'wrk_1', overrides = {}) {
  const now = pastDate();
  return {
    docId,
    projectSyncId,
    workerDocId,
    paymentType: 'ADVANCE',
    amount: 2000,
    paymentDateMillis: 1735776000000,
    paymentMethod: 'Cash',
    notes: 'Weekly advance',
    clientCreatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validCustomCategory(syncId = 'cat-001', overrides = {}) {
  const now = pastDate();
  return {
    syncId,
    name: 'Solar Panels',
    iconKey: 'custom',
    colorHex: 3360821789,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validCustomCurrency(code = 'QAR', overrides = {}) {
  const now = pastDate();
  return {
    code,
    symbol: 'QR ',
    name: 'Qatari Riyal',
    clientCreatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validReminder(syncId = 'rem-001', overrides = {}) {
  const now = pastDate();
  return {
    syncId,
    title: 'Order cement tomorrow at 10 AM',
    description: 'Need 50 bags OPC 53 grade',
    projectSyncId: 'proj-001',
    projectName: 'Sunrise Villa',
    scheduledAtMillis: 1767261600000,
    repeatType: 'WEEKLY',
    customRepeatDays: 1,
    priority: 'HIGH',
    enabled: true,
    status: 'ACTIVE',
    snoozedUntilMillis: 0,
    lastTriggeredAtMillis: 0,
    clientCreatedAt: 1735776000000,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validNotification(syncId = 'notif-001', overrides = {}) {
  const now = pastDate();
  return {
    syncId,
    dedupKey: 'STOCK|proj_1|mat_1|1',
    title: 'Low Cement Stock',
    description: 'Cement fell to 15 Bags (threshold 20 Bags).',
    category: 'STOCK',
    projectSyncId: 'proj-001',
    projectName: 'Sunrise Villa',
    relatedRecordId: '1',
    destinationType: 'MATERIALS',
    createdAtMillis: 1735776000000,
    read: false,
    deleted: false,
    clientUpdatedAt: 1735776000000,
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validNotificationSettings(overrides = {}) {
  const now = pastDate();
  return {
    masterEnabled: true,
    paymentRemindersEnabled: true,
    labourRemindersEnabled: true,
    materialStockAlertsEnabled: true,
    budgetAlertsEnabled: true,
    projectDeadlineRemindersEnabled: true,
    customRemindersEnabled: true,
    defaultReminderHour: 9,
    defaultReminderMinute: 0,
    daysBeforePaymentDue: 3,
    daysBeforeProjectDeadline: 7,
    budgetThreshold1: 75,
    budgetThreshold2: 90,
    budgetThreshold3: 100,
    quietHoursEnabled: true,
    quietStartHour: 22,
    quietStartMinute: 0,
    quietEndHour: 7,
    quietEndMinute: 0,
    soundEnabled: true,
    vibrationEnabled: true,
    clientUpdatedAt: 1735776000000,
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
        host: EMULATOR_HOST,
        port: EMULATOR_PORT,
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

  it('denies unauthenticated read and write across user profile and subcollections', async () => {
    const anonDb = testEnv.unauthenticatedContext().firestore();
    await assertFails(anonDb.collection('users').doc('alice').get());
    await assertFails(anonDb.collection('users').doc('alice').set(validProfile('alice')));
    await assertFails(anonDb.collection('users').doc('alice').collection('projects').get());
    await assertFails(
      anonDb.collection('users').doc('alice').collection('projects').doc('proj-001').set(validProject())
    );
    await assertFails(
      anonDb.collection('users').doc('alice').collection('expenses').doc('exp-001').set(validExpense())
    );
  });

  it('allows owner to CRUD profile and enforces immutability & schema bounds', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const profileRef = aliceDb.collection('users').doc('alice');

    await assertSucceeds(profileRef.set(validProfile('alice')));
    await assertSucceeds(profileRef.get());
    await assertSucceeds(
      profileRef.update({
        preferredCurrency: 'USD',
        preferredMeasurementUnit: 'METERS',
        updatedAt: pastDate(1000),
      })
    );

    // Reject ghost fields, future timestamp, and immutable mutations
    await assertFails(profileRef.update({ isAdmin: true, updatedAt: pastDate(500) }));
    await assertFails(profileRef.update({ createdAt: pastDate(90000), updatedAt: pastDate(500) }));
    await assertFails(profileRef.update({ userId: 'bob', updatedAt: pastDate(500) }));
    await assertFails(profileRef.update({ updatedAt: new Date(Date.now() + 3600000) }));
    await assertSucceeds(profileRef.delete());
  });

  it('allows owner to create, list, update, and delete projects, expenses, materials, labour, categories, currencies', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const userDoc = aliceDb.collection('users').doc('alice');

    // Empty collection lists must succeed without existing() errors
    await assertSucceeds(userDoc.collection('projects').get());
    await assertSucceeds(userDoc.collection('expenses').get());
    await assertSucceeds(userDoc.collection('materials').get());
    await assertSucceeds(userDoc.collection('material_transactions').get());
    await assertSucceeds(userDoc.collection('workers').get());
    await assertSucceeds(userDoc.collection('worker_attendance').get());
    await assertSucceeds(userDoc.collection('worker_payments').get());
    await assertSucceeds(userDoc.collection('custom_categories').get());
    await assertSucceeds(userDoc.collection('custom_currencies').get());

    // Projects
    const projRef = userDoc.collection('projects').doc('proj-001');
    await assertSucceeds(projRef.set(validProject('proj-001')));
    await assertSucceeds(projRef.update({ estimatedBudget: 3000000, archived: true, clientUpdatedAt: 1735900000000, updatedAt: pastDate(1000) }));

    // Expenses
    const expRef = userDoc.collection('expenses').doc('exp-001');
    await assertSucceeds(expRef.set(validExpense('exp-001', 'proj-001')));
    await assertSucceeds(expRef.update({ paymentStatus: 'PARTIALLY_PAID', paidAmount: 10000, clientUpdatedAt: 1735900000000, updatedAt: pastDate(1000) }));

    // Materials & Transactions
    const matRef = userDoc.collection('materials').doc('mat_proj-001_cement');
    await assertSucceeds(matRef.set(validMaterial()));
    await assertSucceeds(matRef.update({ lastUnitPrice: 420, clientUpdatedAt: 1735900000000, updatedAt: pastDate(1000) }));

    const mtxRef = userDoc.collection('material_transactions').doc('mtx_1');
    await assertSucceeds(mtxRef.set(validMaterialTx()));

    // Workers, Attendance, Payments
    const wrkRef = userDoc.collection('workers').doc('wrk_1');
    await assertSucceeds(wrkRef.set(validWorker()));
    await assertSucceeds(wrkRef.update({ rate: 900, active: false, clientUpdatedAt: 1735900000000, updatedAt: pastDate(1000) }));

    const attRef = userDoc.collection('worker_attendance').doc('att_wrk_1_20250102');
    await assertSucceeds(attRef.set(validAttendance()));
    await assertSucceeds(attRef.update({ status: 'HALF_DAY', dayWeight: 0.5, clientUpdatedAt: 1735900000000, updatedAt: pastDate(1000) }));

    const wpyRef = userDoc.collection('worker_payments').doc('wpy_1');
    await assertSucceeds(wpyRef.set(validWorkerPayment()));

    // Custom Category & Currency
    const catRef = userDoc.collection('custom_categories').doc('cat-001');
    await assertSucceeds(catRef.set(validCustomCategory()));

    const curRef = userDoc.collection('custom_currencies').doc('QAR');
    await assertSucceeds(curRef.set(validCustomCurrency()));

    // Deletions
    await assertSucceeds(wpyRef.delete());
    await assertSucceeds(attRef.delete());
    await assertSucceeds(wrkRef.delete());
    await assertSucceeds(mtxRef.delete());
    await assertSucceeds(matRef.delete());
    await assertSucceeds(expRef.delete());
    await assertSucceeds(projRef.delete());
    await assertSucceeds(catRef.delete());
    await assertSucceeds(curRef.delete());
  });

  it('prevents cross-user access to profiles and all construction subcollections', async () => {
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const aliceRoot = ctx.firestore().collection('users').doc('alice');
      await aliceRoot.set(validProfile('alice'));
      await aliceRoot.collection('projects').doc('proj-001').set(validProject('proj-001'));
      await aliceRoot.collection('expenses').doc('exp-001').set(validExpense('exp-001', 'proj-001'));
      await aliceRoot.collection('workers').doc('wrk_1').set(validWorker('wrk_1', 'proj-001'));
    });

    const bobDb = testEnv.authenticatedContext('bob').firestore();
    const aliceAsBob = bobDb.collection('users').doc('alice');

    await assertFails(aliceAsBob.get());
    await assertFails(bobDb.collection('users').get());
    await assertFails(aliceAsBob.collection('projects').get());
    await assertFails(aliceAsBob.collection('projects').doc('proj-001').get());
    await assertFails(aliceAsBob.collection('projects').doc('proj-001').update({ name: 'Hijacked', updatedAt: pastDate(500) }));
    await assertFails(aliceAsBob.collection('expenses').doc('exp-001').delete());
    await assertFails(aliceAsBob.collection('workers').doc('wrk_1').get());
  });

  it('rejects invalid enums, shadow fields, mismatched IDs, negative budgets, and future timestamps', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const userDoc = aliceDb.collection('users').doc('alice');

    // Mismatched syncId vs doc ID
    await assertFails(userDoc.collection('projects').doc('proj-001').set(validProject('proj-999')));
    // Negative budget
    await assertFails(userDoc.collection('projects').doc('proj-002').set(validProject('proj-002', { estimatedBudget: -500 })));
    // Shadow ghost field
    await assertFails(userDoc.collection('projects').doc('proj-003').set(validProject('proj-003', { isVerified: true })));
    // Invalid payment status enum
    await assertFails(userDoc.collection('expenses').doc('exp-bad').set(validExpense('exp-bad', 'proj-001', { paymentStatus: 'OVERDUE' })));
    // Invalid material tx type
    await assertFails(userDoc.collection('material_transactions').doc('mtx_bad').set(validMaterialTx('mtx_bad', 'proj-001', 'mat_1', { type: 'TRANSFER' })));
    // Invalid attendance status
    await assertFails(userDoc.collection('worker_attendance').doc('att_bad').set(validAttendance('att_bad', 'proj-001', 'wrk_1', { status: 'LATE' })));
    // Oversized project name
    await assertFails(userDoc.collection('projects').doc('proj-big').set(validProject('proj-big', { name: 'X'.repeat(151) })));
    // Catch-all unknown collection
    await assertFails(aliceDb.collection('secrets').doc('doc1').set({ data: 'nope' }));
  });

  it('allows owner CRUD on reminders, notifications, and notification_settings while isolating other users', async () => {
    const aliceDb = testEnv.authenticatedContext('alice').firestore();
    const bobDb = testEnv.authenticatedContext('bob').firestore();
    const anonDb = testEnv.unauthenticatedContext().firestore();
    const aliceRoot = aliceDb.collection('users').doc('alice');

    // Empty lists succeed for owner
    await assertSucceeds(aliceRoot.collection('reminders').get());
    await assertSucceeds(aliceRoot.collection('notifications').get());
    await assertSucceeds(aliceRoot.collection('notification_settings').get());

    // Owner creates and updates reminder
    const remRef = aliceRoot.collection('reminders').doc('rem-001');
    await assertSucceeds(remRef.set(validReminder('rem-001')));
    await assertSucceeds(remRef.update({
      status: 'COMPLETED',
      enabled: false,
      clientUpdatedAt: 1735900000000,
      updatedAt: pastDate(1000),
    }));

    // Owner creates and updates notification
    const notifRef = aliceRoot.collection('notifications').doc('notif-001');
    await assertSucceeds(notifRef.set(validNotification('notif-001')));
    await assertSucceeds(notifRef.update({
      read: true,
      clientUpdatedAt: 1735900000000,
      updatedAt: pastDate(1000),
    }));

    // Owner creates and updates notification settings (docId = default)
    const settingsRef = aliceRoot.collection('notification_settings').doc('default');
    await assertSucceeds(settingsRef.set(validNotificationSettings()));
    await assertSucceeds(settingsRef.update({
      budgetThreshold1: 70,
      quietHoursEnabled: false,
      clientUpdatedAt: 1735900000000,
      updatedAt: pastDate(1000),
    }));

    // Invalid doc ID for notification settings must fail
    await assertFails(
      aliceRoot.collection('notification_settings').doc('custom').set(validNotificationSettings())
    );
    // Invalid reminder priority / notification category / out-of-bounds threshold must fail
    await assertFails(
      aliceRoot.collection('reminders').doc('rem-bad').set(validReminder('rem-bad', { priority: 'URGENT' }))
    );
    await assertFails(
      aliceRoot.collection('notifications').doc('notif-bad').set(validNotification('notif-bad', { category: 'PROMO' }))
    );
    await assertFails(
      settingsRef.update({ budgetThreshold3: 500, updatedAt: pastDate(500) })
    );

    // Cross-user and unauthenticated access denied
    const aliceAsBob = bobDb.collection('users').doc('alice');
    await assertFails(aliceAsBob.collection('reminders').get());
    await assertFails(aliceAsBob.collection('reminders').doc('rem-001').get());
    await assertFails(aliceAsBob.collection('reminders').doc('rem-001').delete());
    await assertFails(aliceAsBob.collection('notifications').get());
    await assertFails(aliceAsBob.collection('notifications').doc('notif-001').update({ read: true, updatedAt: pastDate(500) }));
    await assertFails(aliceAsBob.collection('notification_settings').doc('default').get());
    await assertFails(anonDb.collection('users').doc('alice').collection('reminders').get());

    // Owner cleanup deletes succeed
    await assertSucceeds(remRef.delete());
    await assertSucceeds(notifRef.delete());
    await assertSucceeds(settingsRef.delete());
  });
});

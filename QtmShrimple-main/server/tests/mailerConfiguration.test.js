import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { sendOtpEmail } from '../src/utils/mailer.js';

test('missing email transport reports failure without writing the OTP to logs', async () => {
    const keys = ['EMAIL_USER', 'EMAIL_PASS', 'EMAIL_FROM', 'BREVO_API_KEY', 'EMAIL_WEBHOOK_URL'];
    const previous = Object.fromEntries(keys.map(key => [key, process.env[key]]));
    const oldLog = console.log, oldWarn = console.warn;
    const logged = [];
    const syntheticCode = randomBytes(12).toString('hex');
    try {
        keys.forEach(key => { process.env[key] = ''; });
        console.log = (...args) => logged.push(args.join(' '));
        console.warn = (...args) => logged.push(args.join(' '));
        const result = await sendOtpEmail('fixture@example.test', syntheticCode);
        assert.equal(result.success, false);
        assert.ok(logged.every(line => !line.includes(syntheticCode)));
    } finally {
        console.log = oldLog; console.warn = oldWarn;
        for (const key of keys) {
            if (previous[key] === undefined) delete process.env[key]; else process.env[key] = previous[key];
        }
    }
});

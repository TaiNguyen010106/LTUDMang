import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { createDesktopCodes } from '../src/utils/desktopCodes.js';

test('desktop grants require PKCE, are single use, expire and keep identity server-side', () => {
    let now = 1000;
    const codes = createDesktopCodes(() => now);
    const verifier = randomBytes(32).toString('base64url');
    const challenge = createHash('sha256').update(verifier).digest('base64url');
    const code = codes.issue('owner-test-id', challenge);
    assert.equal(codes.redeem(code, randomBytes(32).toString('base64url')), null);
    assert.equal(codes.redeem(code, verifier), 'owner-test-id');
    assert.equal(codes.redeem(code, verifier), null);
    const expired = codes.issue('owner-test-id', challenge);
    now += 120001;
    assert.equal(codes.redeem(expired, verifier), null);
    assert.throws(() => codes.issue('owner-test-id', 'invalid'));
    assert.equal(codes.redeem(undefined, undefined), null);
});

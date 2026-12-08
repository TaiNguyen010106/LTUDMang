import { before, after, test } from 'node:test';
import assert from 'node:assert/strict';
import mongoose from 'mongoose';
import { MongoMemoryServer } from 'mongodb-memory-server';
import bcrypt from 'bcrypt';
import User from '../src/models/User.js';
import Session from '../src/models/Session.js';
import { signIn } from '../src/controllers/authController.js';

let mongo;
let user;

before(async () => {
    process.env.ACCESS_TOKEN_SECRET = 'auth-tests-only-not-a-production-secret';
    mongo = await MongoMemoryServer.create();
    await mongoose.connect(mongo.getUri());
    await Promise.all([User.init(), Session.init()]);
    user = await User.create({
        username: 'webmember',
        email: 'webmember@example.test',
        displayName: 'Web Member',
        password: await bcrypt.hash('test-password', 4),
    });
}, { timeout: 300000 });

after(async () => {
    await mongoose.disconnect();
    await mongo?.stop();
});

const attemptSignIn = async (login) => {
    let statusCode;
    let body;
    const response = {
        cookie() { return this; },
        status(code) { statusCode = code; return this; },
        json(payload) { body = payload; return this; },
    };
    await signIn({ body: { email: login, password: 'test-password' } }, response);
    return { statusCode, body };
};

test('local login accepts the email and username shown by the web form', async () => {
    for (const login of ['webmember@example.test', 'webmember']) {
        const result = await attemptSignIn(login);
        assert.equal(result.statusCode, 200);
        assert.equal(String(result.body.user._id), user.id);
        assert.ok(result.body.accessToken);
    }
});

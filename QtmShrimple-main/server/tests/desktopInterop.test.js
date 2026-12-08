import { before, after, test } from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { spawn } from 'node:child_process';
import { createInterface } from 'node:readline';
import { createHash, randomBytes } from 'node:crypto';
import express from 'express';
import bcrypt from 'bcrypt';
import cookieParser from 'cookie-parser';
import mongoose from 'mongoose';
import { MongoMemoryServer } from 'mongodb-memory-server';
import { io as connect } from 'socket.io-client';
import authRoutes from '../src/routes/authRoute.js';
import conversationRoutes from '../src/routes/conversationRoute.js';
import messageRoutes from '../src/routes/messageRoute.js';
import { protectedRoute } from '../src/middlewares/authMiddleware.js';
import { app, io, server } from '../src/socket/socket.js';
import User from '../src/models/User.js';
import Friend from '../src/models/Friend.js';
import Session from '../src/models/Session.js';

let mongo, base;
const sockets = [];
before(async () => {
    process.env.ACCESS_TOKEN_SECRET = randomBytes(32).toString('hex');
    mongo = await MongoMemoryServer.create();
    await mongoose.connect(mongo.getUri());
    app.use(express.json()); app.use(cookieParser());
    app.use('/api/auth', authRoutes);
    app.use('/api/conversations', protectedRoute, conversationRoutes);
    app.use('/api/messages', protectedRoute, messageRoutes);
    server.listen(0, '127.0.0.1'); await once(server, 'listening');
    base = `http://127.0.0.1:${server.address().port}/api`;
}, { timeout: 300000 });
after(async () => {
    sockets.forEach(socket => socket.disconnect());
    await new Promise(resolve => io.close(resolve));
    await mongoose.disconnect(); await mongo?.stop();
});

const request = async (path, body, token, cookie) => {
    const response = await fetch(base + path, { method: 'POST',
        headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}),
            ...(cookie ? { Cookie: cookie } : {}) }, body: JSON.stringify(body) });
    return { status: response.status, data: await response.json(), cookie: response.headers.get('set-cookie')?.split(';')[0] };
};
const event = (socket, name) => new Promise((resolve, reject) => {
    const handler = payload => { clearTimeout(timeout); resolve(payload); };
    const timeout = setTimeout(() => { socket.off(name, handler); reject(new Error('Missing realtime event')); }, 5000);
    socket.once(name, handler);
});

test('browser and desktop sessions exchange realtime messages; PKCE creates its own refresh cookie and rejects replay', async () => {
    const password = randomBytes(24).toString('hex');
    const hash = await bcrypt.hash(password, 4);
    const [webUser, desktopUser] = await User.create(['web', 'desktop'].map(name => ({
        displayName: name, email: `${name}@interop.example.test`, username: `interop_${name}`,
        password: hash, isProfileComplete: true,
    })));
    await Friend.create({ userA: webUser._id, userB: desktopUser._id });
    const web = await request('/auth/signin', { email: webUser.email, password });
    const browserLogin = await request('/auth/signin', { email: desktopUser.email, password });
    assert.equal(web.status, 200); assert.equal(browserLogin.status, 200);
    const verifier = randomBytes(32).toString('base64url');
    const challenge = createHash('sha256').update(verifier).digest('base64url');
    assert.equal((await request('/auth/desktop-code', { challenge })).status, 401);
    const grant = await request('/auth/desktop-code', { challenge }, browserLogin.data.accessToken);
    assert.equal(grant.status, 200);
    assert.equal((await request('/auth/desktop-exchange', { code: grant.data.code, verifier: randomBytes(32).toString('base64url') })).status, 401);
    const desktop = await request('/auth/desktop-exchange', { code: grant.data.code, verifier });
    assert.equal(desktop.status, 200);
    assert.equal(desktop.data.user._id, desktopUser.id);
    assert.ok(desktop.cookie); assert.notEqual(desktop.cookie, browserLogin.cookie);
    assert.equal((await request('/auth/desktop-exchange', { code: grant.data.code, verifier })).status, 401);
    assert.equal((await request('/auth/refresh', {}, null, desktop.cookie)).status, 200);
    assert.equal(await Session.countDocuments({ userId: desktopUser._id }), 2);

    for (const session of [web, desktop]) {
        const socket = connect(base.replace('/api', ''), { auth: { token: session.data.accessToken }, transports: ['websocket'], forceNew: true });
        sockets.push(socket); await once(socket, 'connect');
    }
    const incomingDesktop = event(sockets[1], 'newMessage');
    const sent = await request('/messages/direct', { recipientId: desktopUser.id, content: 'Web → Java fixture' }, web.data.accessToken);
    assert.equal(sent.status, 201);
    assert.equal((await incomingDesktop).content, 'Web → Java fixture');
    const incomingWeb = event(sockets[0], 'newMessage');
    const reply = await request('/messages/direct', { recipientId: webUser.id, conversationId: sent.data.message.conversationId,
        content: 'Java → Web fixture' }, desktop.data.accessToken);
    assert.equal(reply.status, 201); assert.equal((await incomingWeb).content, 'Java → Web fixture');
    const history = await fetch(`${base}/conversations/${sent.data.message.conversationId}/messages`, {
        headers: { Authorization: `Bearer ${desktop.data.accessToken}` },
    });
    assert.equal(history.status, 200); assert.equal((await history.json()).messages.length, 2);
});

test('actual Java client and JavaScript web transport exchange direct and group messages', {
    skip: !process.env.SHRIMPLE_JAVA_TEST_CLASSPATH, timeout: 40000,
}, async () => {
    const password = randomBytes(24).toString('hex');
    const hash = await bcrypt.hash(password, 4);
    const [webUser, desktopUser, member] = await User.create(['sender', 'swing', 'member'].map(name => ({
        displayName: name, email: `${name}@java-fixture.example.test`, username: `java_fixture_${name}`,
        password: hash, isProfileComplete: true,
    })));
    for (const friend of [desktopUser, member]) {
        const [userA, userB] = [webUser.id, friend.id].sort();
        await Friend.create({ userA, userB });
    }
    const web = await request('/auth/signin', { email: webUser.email, password });
    assert.equal(web.status, 200);
    const origin = new URL(base).origin;
    const socket = connect(origin, { auth: { token: web.data.accessToken }, transports: ['websocket'], forceNew: true });
    sockets.push(socket);
    await once(socket, 'connect', { signal: AbortSignal.timeout(8000) });

    const java = spawn('java', ['-cp', process.env.SHRIMPLE_JAVA_TEST_CLASSPATH, 'vn.shrimple.desktop.NativeInteropProbe'],
        { stdio: ['pipe', 'pipe', 'inherit'], windowsHide: true });
    const output = createInterface({ input: java.stdout });
    const exited = once(java, 'exit');
    try {
        const ready = once(output, 'line', { signal: AbortSignal.timeout(12000) });
        java.stdin.end(JSON.stringify({ base: origin, email: desktopUser.email, password,
            webUserId: webUser.id, desktopUserId: desktopUser.id }));
        assert.equal((await ready)[0], 'READY');

        const group = await request('/conversations', { isGroup: true, name: 'Java fixture',
            memberIds: [desktopUser.id, member.id] }, web.data.accessToken);
        assert.equal(group.status, 201);
        for (const [kind, target] of [['direct', { recipientId: desktopUser.id }],
            ['group', { conversationId: group.data.conversation._id }]]) {
            const received = event(socket, 'newMessage');
            const sent = request('/messages/' + kind, { ...target, content: 'web to Swing ' + kind }, web.data.accessToken);
            const [message, response] = await Promise.all([received, sent]);
            assert.equal(response.status, 201);
            assert.equal(message.content, 'Swing to web ' + kind);
        }
        assert.equal((await exited)[0], 0);
    } finally {
        output.close();
        if (java.exitCode === null) java.kill();
    }
});

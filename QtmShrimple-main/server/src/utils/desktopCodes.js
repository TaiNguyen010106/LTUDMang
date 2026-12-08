import { randomBytes, createHash } from 'node:crypto';

// Process-local, single-use PKCE grants. No refresh/access token crosses the browser URL.
export const createDesktopCodes = (now = Date.now) => {
    const grants = new Map();
    const prune = () => { for (const [key, grant] of grants) if (grant.expiresAt <= now()) grants.delete(key); };
    return {
        issue(userId, challenge) {
            prune();
            if (!/^[A-Za-z0-9_-]{43}$/.test(challenge || '')) throw new Error('Invalid challenge');
            if (grants.size >= 1000) throw new Error('Too many pending desktop logins');
            const code = randomBytes(32).toString('base64url');
            grants.set(createHash('sha256').update(code).digest('hex'), { userId, challenge, expiresAt: now() + 120000 });
            return code;
        },
        redeem(code, verifier) {
            prune();
            if (!/^[A-Za-z0-9_-]{43}$/.test(code || '') || !/^[A-Za-z0-9_-]{43,128}$/.test(verifier || '')) return null;
            const key = createHash('sha256').update(code).digest('hex');
            const grant = grants.get(key);
            if (!grant || createHash('sha256').update(verifier).digest('base64url') !== grant.challenge) return null;
            grants.delete(key);
            return grant.userId;
        },
    };
};

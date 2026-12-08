import { useState } from 'react';
import SignInPage from './SignInPage.jsx';
import api from '../lib/axios.js';
import { useAuthStore } from '../stores/useAuthStore.js';

export default function DesktopLoginPage() {
    const user = useAuthStore(state => state.user);
    const [status, setStatus] = useState('');
    const [busy, setBusy] = useState(false);
    const finish = async () => {
        if (busy) return;
        setBusy(true);
        try {
            const params = new URLSearchParams(location.search);
            const state = params.get('state'), challenge = params.get('challenge');
            const redirectValue = params.get('redirect_uri');
            if (!/^[A-Za-z0-9_-]{43}$/.test(state || '') || !/^[A-Za-z0-9_-]{43}$/.test(challenge || '')) {
                throw new Error('Yêu cầu không hợp lệ. Mở lại đăng nhập từ ứng dụng Java.');
            }
            let nativeRedirect = null;
            if (redirectValue) {
                nativeRedirect = new URL(redirectValue);
                if (nativeRedirect.protocol !== 'http:' || nativeRedirect.hostname !== '127.0.0.1' ||
                    nativeRedirect.pathname !== '/callback' || nativeRedirect.username || nativeRedirect.password ||
                    nativeRedirect.search || nativeRedirect.hash || !nativeRedirect.port) {
                    throw new Error('Địa chỉ trả về ứng dụng Java không hợp lệ.');
                }
            }
            const { data } = await api.post('/api/auth/desktop-code', { challenge });
            if (nativeRedirect) {
                nativeRedirect.searchParams.set('state', state);
                nativeRedirect.searchParams.set('code', data.code);
                location.replace(nativeRedirect.toString());
                return;
            }
            const response = await fetch('/desktop-auth/complete', { method: 'POST',
                body: new URLSearchParams({ state, code: data.code }) });
            if (!response.ok) throw new Error('Phiên Java hết hạn. Hãy mở lại từ ứng dụng.');
            history.replaceState(null, '', '/desktop-login');
            setStatus('Đã gửi đăng nhập về Shrimple Java. Bạn có thể đóng tab này.');
        } catch (e) { setStatus(e.response?.data?.message || e.message); }
        finally { setBusy(false); }
    };
    const hasNativeCallback = new URLSearchParams(location.search).has('redirect_uri');
    if (!globalThis.__SHRIMPLE_CONFIG__?.desktop && !hasNativeCallback) return <p>Trang này chỉ dùng với Shrimple Java.</p>;
    if (!user) return <SignInPage onAuthenticated={finish} />;
    return <main style={{ maxWidth: 600, margin: '15vh auto', padding: 24 }}>
        <h1>Đăng nhập Shrimple Java</h1>
        <p>Tiếp tục với {user.displayName || user.username}</p>
        <button type="button" disabled={busy || status.startsWith('Đã gửi')} onClick={finish}>Đăng nhập vào Java</button>
        <button type="button" disabled={busy} onClick={() => useAuthStore.getState().signOut()}>Đổi tài khoản</button>
        {status && <p role="status">{status}</p>}
    </main>;
}

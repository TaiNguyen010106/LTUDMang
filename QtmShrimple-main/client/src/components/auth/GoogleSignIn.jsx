import { useEffect, useRef, useState } from 'react';
import { GoogleLogin } from '@react-oauth/google';
import { useNavigate } from 'react-router-dom';
import api from '../../lib/axios.js';
import { GOOGLE_CLIENT_ID } from '../../config/env.js';
import { useAuthStore } from '../../stores/useAuthStore.js';

export default function GoogleSignIn(props) {
    const desktop = globalThis.__SHRIMPLE_CONFIG__?.desktop && location.pathname !== '/desktop-login';
    const navigate = useNavigate();
    const [pending, setPending] = useState(false);
    const [error, setError] = useState('');
    const controller = useRef(null);
    useEffect(() => () => controller.current?.abort(), []);
    if (!GOOGLE_CLIENT_ID) return <p role="status">Google chưa được cấu hình. Bạn có thể dùng email.</p>;
    if (!desktop) return <GoogleLogin {...props} />;
    const start = async () => {
        controller.current?.abort();
        const current = new AbortController(); controller.current = current;
        setPending(true); setError('');
        const timeout = setTimeout(() => current.abort(), 10 * 60 * 1000);
        const options = { method: 'POST', signal: current.signal,
            headers: { 'X-Desktop-Nonce': globalThis.__SHRIMPLE_DESKTOP_NONCE__ } };
        try {
            const opened = await fetch('/desktop-auth/start', options);
            if (!opened.ok) throw new Error('Không mở được trình duyệt đăng nhập.');
            while (!current.signal.aborted) {
                const response = await fetch('/desktop-auth/poll', options);
                if (!response.ok) throw new Error('Không nhận được phiên đăng nhập.');
                const grant = await response.json();
                if (grant.code) {
                    const { data } = await api.post('/api/auth/desktop-exchange', grant, { signal: current.signal });
                    useAuthStore.getState().clearState();
                    useAuthStore.getState().setAccessToken(data.accessToken);
                    await useAuthStore.getState().fetchMe();
                    navigate(data.user.isProfileComplete ? '/chat' : '/complete-profile');
                    return;
                }
                await new Promise(resolve => setTimeout(resolve, 1000));
            }
        } catch (e) {
            if (!current.signal.aborted) setError(e.response?.data?.message || e.message);
        } finally {
            clearTimeout(timeout);
            if (controller.current === current) { setPending(false); controller.current = null; }
        }
    };
    return <div>
        <button type="button" disabled={pending} onClick={start} style={{ width: '100%', padding: 12, borderRadius: 24 }}>
            {pending ? 'Đang chờ trình duyệt…' : 'Tiếp tục với Google'}
        </button>
        {pending && <button type="button" onClick={() => { controller.current?.abort(); setPending(false); }}>Hủy</button>}
        {error && <p role="alert">{error}</p>}
    </div>;
}

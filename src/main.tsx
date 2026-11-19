import {createRoot} from 'react-dom/client';
import App from './App.tsx';
import { AuthProvider } from './context/AuthContext.tsx';
import { VerifyDocumentPage, codeFromPath } from './components/documents/VerifyDocumentPage.tsx';
import './index.css';

// Public, login-free route: /verify/<code> (target of the QR code printed on every document).
const verifyCode = codeFromPath(window.location.pathname);

createRoot(document.getElementById('root')!).render(
  verifyCode ? (
    <VerifyDocumentPage code={verifyCode} />
  ) : (
    <AuthProvider>
      <App />
    </AuthProvider>
  )
);

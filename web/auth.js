// yoo.bot website: Firebase login (email/password + Google) and early-access waitlist.
// Fill in /firebase-config.js with your Firebase web app config to turn this on.
import { firebaseConfig } from "/firebase-config.js";

const SDK = "https://www.gstatic.com/firebasejs/13.4.0";

const $ = (id) => document.getElementById(id);
const authNote = $("authNote");
const waitNote = $("waitlistNote");
const note = (el, msg, kind = "") => { el.textContent = msg; el.className = `form-note ${kind}`; };

const configured = firebaseConfig && firebaseConfig.apiKey && !firebaseConfig.apiKey.startsWith("YOUR_");

let fb = null; // lazy-loaded Firebase modules + instances
async function firebase() {
  if (fb) return fb;
  if (!configured) throw new Error("not-configured");
  const [{ initializeApp }, authMod, fsMod] = await Promise.all([
    import(`${SDK}/firebase-app.js`),
    import(`${SDK}/firebase-auth.js`),
    import(`${SDK}/firebase-firestore.js`),
  ]);
  const app = initializeApp(firebaseConfig);
  fb = { app, auth: authMod.getAuth(app), db: fsMod.getFirestore(app), authMod, fsMod };
  return fb;
}

const friendly = (err) => {
  if (err?.message === "not-configured") return "Login isn’t connected yet. Add your Firebase config to firebase-config.js.";
  const map = {
    "auth/invalid-email": "That email doesn’t look right.",
    "auth/missing-password": "Please enter your password.",
    "auth/weak-password": "Password needs at least 6 characters.",
    "auth/email-already-in-use": "This email already has an account. Try signing in.",
    "auth/invalid-credential": "Email or password is wrong.",
    "auth/wrong-password": "Email or password is wrong.",
    "auth/user-not-found": "No account with this email yet.",
    "auth/too-many-requests": "Too many tries. Please wait a minute.",
    "auth/popup-closed-by-user": "Google sign-in was closed.",
    "auth/network-request-failed": "Network problem. Check your connection.",
    "permission-denied": "Couldn’t save right now. Please try again later.",
  };
  return map[err?.code] || "Something went wrong. Please try again.";
};

// ---------- sign in / create account ----------
let mode = "signin";
const form = $("authForm");
const submit = $("authSubmit");
const nameField = $("nameField");
const forgotBtn = $("forgotBtn");

document.querySelectorAll(".tab").forEach((tab) => {
  tab.addEventListener("click", () => {
    mode = tab.dataset.mode;
    document.querySelectorAll(".tab").forEach((t) => t.classList.toggle("active", t === tab));
    const signup = mode === "signup";
    nameField.hidden = !signup;
    forgotBtn.hidden = signup;
    submit.textContent = signup ? "Create account" : "Sign in";
    form.password.autocomplete = signup ? "new-password" : "current-password";
    note(authNote, "");
  });
});

form.addEventListener("submit", async (e) => {
  e.preventDefault();
  const email = form.email.value.trim();
  const password = form.password.value;
  if (!email || !password) return note(authNote, "Please enter your email and password.", "err");
  submit.disabled = true;
  note(authNote, mode === "signup" ? "Creating your account…" : "Signing in…");
  try {
    const { auth, authMod } = await firebase();
    if (mode === "signup") {
      const cred = await authMod.createUserWithEmailAndPassword(auth, email, password);
      const name = form.name.value.trim();
      if (name) await authMod.updateProfile(cred.user, { displayName: name });
      await authMod.sendEmailVerification(cred.user).catch(() => {});
      note(authNote, "Account created. Check your email to verify it.", "ok");
    } else {
      await authMod.signInWithEmailAndPassword(auth, email, password);
      note(authNote, "");
    }
  } catch (err) {
    note(authNote, friendly(err), "err");
  } finally {
    submit.disabled = false;
  }
});

forgotBtn.addEventListener("click", async () => {
  const email = form.email.value.trim();
  if (!email) return note(authNote, "Type your email above first.", "err");
  try {
    const { auth, authMod } = await firebase();
    await authMod.sendPasswordResetEmail(auth, email);
    note(authNote, "Password reset link sent. Check your email.", "ok");
  } catch (err) {
    note(authNote, friendly(err), "err");
  }
});

$("googleBtn").addEventListener("click", async () => {
  try {
    const { auth, authMod } = await firebase();
    await authMod.signInWithPopup(auth, new authMod.GoogleAuthProvider());
  } catch (err) {
    note(authNote, friendly(err), "err");
  }
});

$("signOutBtn").addEventListener("click", async () => {
  const { auth, authMod } = await firebase();
  await authMod.signOut(auth);
});

// Show signed-in state.
const openBtn = $("openLogin");
if (configured) {
  firebase().then(({ auth, authMod }) => {
    authMod.onAuthStateChanged(auth, (user) => {
      $("authForms").hidden = !!user;
      $("accountView").hidden = !user;
      if (user) {
        $("accountEmail").textContent = user.displayName ? `${user.displayName} · ${user.email}` : user.email;
        openBtn.textContent = "My account";
        note(authNote, "");
      } else {
        openBtn.textContent = "Sign in";
      }
    });
  }).catch(() => {});
}

// ---------- early-access waitlist ----------
$("waitlistForm").addEventListener("submit", async (e) => {
  e.preventDefault();
  const input = e.target.email;
  const email = input.value.trim().toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return note(waitNote, "Please enter a valid email.", "err");
  const btn = e.target.querySelector("button");
  btn.disabled = true;
  try {
    const { db, fsMod } = await firebase();
    await fsMod.addDoc(fsMod.collection(db, "waitlist"), {
      email,
      source: "website",
      createdAt: fsMod.serverTimestamp(),
    });
    input.value = "";
    note(waitNote, "Thanks! Your download link is ready below.", "ok");
    const card = $("apkCard");
    card.hidden = false;
    card.scrollIntoView({ behavior: "smooth", block: "nearest" });
  } catch (err) {
    note(waitNote, err?.message === "not-configured"
      ? "Early access opens soon. Please check back shortly."
      : friendly(err), "err");
  } finally {
    btn.disabled = false;
  }
});

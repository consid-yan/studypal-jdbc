<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ page import="com.studypal.service.AuthService" %>
<%@ page import="com.studypal.domain.model.user.account.Role" %>
<%@ page import="com.studypal.domain.model.user.account.UserAccount" %>
<%@ page import="com.studypal.service.AuthService.AdminDetails" %>
<%@ page import="com.studypal.service.AuthService.LecturerDetails" %>
<%@ page import="com.studypal.service.AuthService.StudentDetails" %>
<%
    String registerErrorField = null;
    // Only handle POST requests
    if ("POST".equalsIgnoreCase(request.getMethod())) {
        String action = request.getParameter("action");
        AuthService authService = new AuthService();

        if ("login".equals(action)) {
            String username = request.getParameter("username");
            String password = request.getParameter("password");

            try {
                UserAccount user = authService.authenticate(username, password);
                if (user != null) {
                    session.setAttribute("user", user);
                    session.setAttribute("currentRole", user.getRole().name());

                    Role role = user.getRole();
                    if (role == Role.LECTURER) {
                        LecturerDetails detail = authService.getLecturerDetail(user.getId().value());
                        session.setAttribute("roleDetail", detail);
                        response.sendRedirect(request.getContextPath() + "/lecturer-home.jsp?role=LECTURER");
                        return;
                    } else if (role == Role.STUDENT) {
                        StudentDetails detail = authService.getStudentDetail(user.getId().value());
                        session.setAttribute("roleDetail", detail);
                        response.sendRedirect(request.getContextPath() + "/student-home.jsp?role=STUDENT");
                        return;
                    } else if (role == Role.ADMIN) {
                        AdminDetails detail = authService.getAdminDetail(user.getId().value());
                        session.setAttribute("roleDetail", detail);
                        response.sendRedirect(request.getContextPath() + "/admin-home.jsp?role=ADMIN");
                        return;
                    }
                } else {
                    request.setAttribute("error", "Invalid username or password.");
                }
            } catch (Exception e) {
                request.setAttribute("error", "Login failed: " + e.getMessage());
            }
        } else if ("register".equals(action)) {
            String username = request.getParameter("username");
            String fullName = request.getParameter("fullName");
            String email = request.getParameter("email");
            String phone = request.getParameter("phone");
            String password = request.getParameter("password");
            String passwordConfirm = request.getParameter("passwordConfirm");

            if (password == null || !password.equals(passwordConfirm)) {
                request.setAttribute("error", "Passwords do not match.");
                registerErrorField = "password";
                request.setAttribute("registerErrorField", registerErrorField);
            } else {
                try {
                    String result = authService.registerStudent(username, email, password, fullName, phone);
                    if (result == null) {
                        // Registration succeeded: a null result means no error
                        UserAccount user = authService.authenticate(username, password);
                        session.setAttribute("user", user);
                        session.setAttribute("currentRole", "STUDENT");
                        StudentDetails detail = authService.getStudentDetail(user.getId().value());
                        session.setAttribute("roleDetail", detail);
                        response.sendRedirect(request.getContextPath() + "/student-home.jsp?role=STUDENT");
                        return;
                    } else {
                        if (result.startsWith("Email")) {
                            request.setAttribute("error", "This email is already in use.");
                            registerErrorField = "email";
                        } else if (result.startsWith("Username '")) {
                            request.setAttribute("error", "This username is already taken.");
                            registerErrorField = "username";
                        } else {
                            request.setAttribute("error", result);
                        }
                        request.setAttribute("registerErrorField", registerErrorField);
                    }
                } catch (Exception e) {
                    request.setAttribute("error", "Registration failed: " + e.getMessage());
                }
            }
        }
    }
%>
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>StudyPal Campus Gateway</title>
<script src="https://cdn.tailwindcss.com"></script>
<link href="https://fonts.googleapis.com/css2?family=Noto+Sans+SC:wght@400;700;900&family=Press+Start+2P&family=Inter:wght@400;600;700&display=swap" rel="stylesheet">
<script>
tailwind.config = {
  theme: {
    extend: {
      colors: {
        cream: '#F4EBDD',
        creamLight: '#F7F0E4',
        card: '#FFF9EF',
        textDark: '#2E241B',
        textMuted: '#766A5D',
        primary: '#3F5F46',
        accent: '#B76E45',
        border: '#E2D2BD',
      },
      fontFamily: {
        pixel: ['"Press Start 2P"', 'monospace'],
        sans: ['"Inter"', '"Noto Sans SC"', 'sans-serif'],
      }
    }
  }
}
</script>
<style>
@keyframes float-mascot {
  0%, 100% { transform: translateY(0px); }
  50% { transform: translateY(-6px); }
}
@keyframes float-char {
  0%, 100% { transform: translate(0, 0); }
  25% { transform: translate(4px, -6px); }
  50% { transform: translate(-3px, -4px); }
  75% { transform: translate(5px, 3px); }
}
@keyframes blink-eyes {
  0%, 90%, 100% { opacity: 1; }
  95% { opacity: 0; }
}
@keyframes dash-flow {
  0% { stroke-dashoffset: 20; }
  100% { stroke-dashoffset: 0; }
}
@keyframes progress-bar {
  0% { width: 0; }
  100% { width: 76%; }
}
@keyframes fade-in-up {
  from { opacity: 0; transform: translateY(12px); }
  to { opacity: 1; transform: translateY(0); }
}
@keyframes float-label {
  0%, 100% { transform: translateY(0) translateX(0); opacity: 0.4; }
  33% { transform: translateY(-5px) translateX(2px); opacity: 0.6; }
  66% { transform: translateY(2px) translateX(-2px); opacity: 0.5; }
}
@keyframes card-move {
  0%, 100% { transform: translateX(0) translateY(0); opacity: 0.7; }
  50% { transform: translateX(12px) translateY(-4px); opacity: 1; }
}

.float-char { animation: float-char 6s ease-in-out infinite; }
.blink-eyes { animation: blink-eyes 3s ease-in-out infinite; }
.float-label { animation: float-label 4s ease-in-out infinite; }
.card-move { animation: card-move 4s ease-in-out infinite; }
.fade-in { animation: fade-in-up 0.6s ease-out both; }

.warm-card {
  background: #FFF9EF;
  border: 1px solid #E2D2BD;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(46, 36, 27, 0.06);
}

.paper-texture {
  background-image: url("data:image/svg+xml,%3Csvg width='40' height='40' xmlns='http://www.w3.org/2000/svg'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='0.9' numOctaves='4' stitchTiles='stitch'/%3E%3C/filter%3E%3Crect width='40' height='40' filter='url(%23n)' opacity='0.015'/%3E%3C/svg%3E");
}

body {
  background-color: #F4EBDD;
  min-height: 100vh;
  overflow-x: hidden;
}

.auth-input {
  width: 100%;
  height: 46px;
  padding: 0 14px;
  border: 1px solid #E2D2BD;
  border-radius: 8px;
  background: #FFF9EF;
  font-size: 14px;
  color: #2E241B;
  transition: border-color 0.2s;
  outline: none;
}
.auth-input:focus {
  border-color: #3F5F46;
  box-shadow: 0 0 0 3px rgba(63, 95, 70, 0.08);
}
.auth-input::placeholder {
  color: #766A5D;
  opacity: 0.7;
}

.auth-btn {
  width: 100%;
  height: 50px;
  border: none;
  border-radius: 8px;
  background: #3F5F46;
  color: #fff;
  font-size: 16px;
  font-weight: 700;
  cursor: pointer;
  transition: all 0.2s;
}
.auth-btn:hover {
  background: #345040;
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(63, 95, 70, 0.25);
}
</style>
</head>
<%
    String error = (String) request.getAttribute("error");
    String submittedAction = request.getParameter("action");
    boolean showRegisterForm = error != null && "register".equals(submittedAction);
    String errorField = (String) request.getAttribute("registerErrorField");
    String submittedFullName = showRegisterForm && request.getParameter("fullName") != null ? request.getParameter("fullName") : "";
    String submittedUsername = showRegisterForm && !"username".equals(errorField) && request.getParameter("username") != null ? request.getParameter("username") : "";
    String submittedEmail = showRegisterForm && !"email".equals(errorField) && request.getParameter("email") != null ? request.getParameter("email") : "";
    String submittedPhone = showRegisterForm && request.getParameter("phone") != null ? request.getParameter("phone") : "";
%>
<body class="font-sans text-textDark paper-texture">

<!-- Top Navigation -->
<nav class="fixed top-0 left-0 w-full h-14 flex items-center justify-between px-8 z-50 bg-cream/90 backdrop-blur border-b border-border">
  <div class="flex items-center gap-2">
    <span class="font-pixel text-[10px] text-primary">StudyPal</span>
    <span class="font-pixel text-[10px] text-accent">Campus</span>
  </div>
  <a href="${pageContext.request.contextPath}/index.jsp" class="text-sm text-textMuted border border-border rounded-full px-4 py-1.5 hover:border-primary hover:text-primary transition-colors">Back Home</a>
</nav>

<!-- Floating labels background -->
<div class="absolute inset-0 overflow-hidden pointer-events-none">
  <span class="absolute top-[18%] left-[5%] font-pixel text-[9px] text-primary/20 float-label" style="animation-delay: 0s;">Course</span>
  <span class="absolute top-[30%] right-[8%] font-pixel text-[9px] text-accent/20 float-label" style="animation-delay: 0.8s;">Task</span>
  <span class="absolute bottom-[35%] left-[8%] font-pixel text-[9px] text-primary/15 float-label" style="animation-delay: 1.6s;">Progress</span>
  <span class="absolute top-[60%] right-[5%] font-pixel text-[9px] text-accent/15 float-label" style="animation-delay: 2.4s;">Dashboard</span>
  <span class="absolute bottom-[18%] left-[15%] font-pixel text-[9px] text-primary/20 float-label" style="animation-delay: 3.2s;">SubTask</span>
</div>

<!-- Main Content -->
<main class="min-h-screen flex items-center justify-center pt-14 px-6 py-10">
  <div class="w-full max-w-6xl grid grid-cols-1 lg:grid-cols-2 gap-12 items-center relative">

    <!-- Left: Introduction -->
    <div class="flex flex-col items-start gap-5 z-10">
      <!-- Pixel decorations -->
      <div class="absolute -top-2 left-0 float-char" style="animation-delay: 0s;">
        <svg width="32" height="32" viewBox="0 0 12 12" style="image-rendering: pixelated;">
          <rect x="3" y="0" width="6" height="2" fill="#E2D2BD"/>
          <rect x="2" y="2" width="8" height="6" fill="#FFF9EF"/>
          <rect x="2" y="2" width="8" height="1" fill="#B76E45"/>
          <rect x="4" y="4" width="4" height="1" fill="#766A5D"/>
          <rect x="4" y="6" width="3" height="1" fill="#766A5D"/>
          <rect x="3" y="8" width="6" height="2" fill="#E2D2BD"/>
        </svg>
      </div>

      <p class="font-pixel text-[8px] text-textMuted/70 tracking-widest mt-8">STUDYPAL CAMPUS SYSTEM</p>
      <h1 class="font-pixel text-lg md:text-2xl leading-relaxed text-primary">
        Campus Gateway
      </h1>
      <p class="text-base md:text-lg text-textMuted leading-[1.8] max-w-md">
        Sign in to continue to your role-based workspace.<br>
        StudyPal connects courses, tasks, task progress, and role-based dashboards in one structured campus console.
      </p>

      <div class="warm-card p-4 max-w-md mt-2">
        <h3 class="text-sm font-bold text-textDark mb-3">System scope</h3>
        <ul class="text-sm text-textMuted leading-[1.8] space-y-1 list-none pl-0">
          <li class="flex items-start gap-2"><span class="w-1.5 h-1.5 rounded-full bg-primary mt-2 flex-shrink-0"></span>Course management</li>
          <li class="flex items-start gap-2"><span class="w-1.5 h-1.5 rounded-full bg-accent mt-2 flex-shrink-0"></span>Task progress tracking</li>
          <li class="flex items-start gap-2"><span class="w-1.5 h-1.5 rounded-full bg-textMuted mt-2 flex-shrink-0"></span>SubTask progress updates</li>
          <li class="flex items-start gap-2"><span class="w-1.5 h-1.5 rounded-full bg-primary mt-2 flex-shrink-0"></span>Role-based dashboards</li>
        </ul>
        <p class="text-xs text-textMuted/70 mt-3 border-t border-border pt-3 leading-[1.7]">
          Your role is detected automatically after authentication. New public accounts are created as STUDENT.
        </p>
      </div>

      <!-- Dashed connection line decoration -->
      <div class="hidden lg:block mt-2">
        <svg width="260" height="24" class="opacity-30">
          <text x="0" y="14" class="font-pixel" font-size="7" fill="#3F5F46">Course</text>
          <line x1="42" y1="10" x2="62" y2="10" stroke="#3F5F46" stroke-width="1" stroke-dasharray="3 2" style="animation: dash-flow 2s linear infinite;"/>
          <text x="66" y="14" class="font-pixel" font-size="7" fill="#B76E45">Task</text>
          <line x1="92" y1="10" x2="112" y2="10" stroke="#B76E45" stroke-width="1" stroke-dasharray="3 2" style="animation: dash-flow 2s linear infinite; animation-delay:0.3s;"/>
          <text x="116" y="14" class="font-pixel" font-size="7" fill="#3F5F46">Progress</text>
          <line x1="160" y1="10" x2="180" y2="10" stroke="#3F5F46" stroke-width="1" stroke-dasharray="3 2" style="animation: dash-flow 2s linear infinite; animation-delay:0.6s;"/>
          <text x="184" y="14" class="font-pixel" font-size="7" fill="#B76E45">Dashboard</text>
        </svg>
      </div>
    </div>

    <!-- Right: Auth Card -->
    <div class="relative z-10">
      <!-- Floating pixel notebook -->
      <div class="absolute -top-8 -right-4 float-char" style="animation-delay: 1s;">
        <svg width="28" height="28" viewBox="0 0 12 12" style="image-rendering: pixelated;">
          <rect x="2" y="1" width="8" height="10" fill="#FFF9EF"/>
          <rect x="2" y="1" width="8" height="2" fill="#3F5F46"/>
          <rect x="4" y="4" width="5" height="1" fill="#E2D2BD"/>
          <rect x="4" y="6" width="4" height="1" fill="#E2D2BD"/>
          <rect x="4" y="8" width="3" height="1" fill="#E2D2BD"/>
          <rect x="1" y="3" width="1" height="2" fill="#B76E45"/>
          <rect x="1" y="6" width="1" height="2" fill="#B76E45"/>
        </svg>
      </div>
      <!-- Floating pixel ID card -->
      <div class="absolute -bottom-6 -left-6 float-char" style="animation-delay: 3s;">
        <svg width="32" height="24" viewBox="0 0 16 10" style="image-rendering: pixelated;">
          <rect x="0" y="0" width="16" height="10" fill="#FFF9EF" rx="1"/>
          <rect x="0" y="0" width="16" height="2" fill="#3F5F46"/>
          <rect x="1" y="3" width="4" height="4" fill="#E2D2BD"/>
          <rect x="2" y="4" width="2" height="2" fill="#766A5D"/>
          <rect x="7" y="4" width="6" height="1" fill="#E2D2BD"/>
          <rect x="7" y="6" width="4" height="1" fill="#E2D2BD"/>
        </svg>
      </div>

      <div class="warm-card p-6 md:p-8 w-full max-w-[460px] mx-auto fade-in">

        <%-- Error Message --%>
        <% if (error != null) { %>
          <div class="w-full max-w-[460px] mx-auto mb-4 p-3 rounded-lg text-sm font-semibold bg-red-50 text-red-700 border border-red-200"><%= error %></div>
        <% } %>

        <!-- Login Form -->
        <form id="form-login"
              method="post"
              action="${pageContext.request.contextPath}/auth.jsp"
              class="<%= showRegisterForm ? "hidden" : "" %>">
          <h2 class="text-xl font-bold text-textDark mb-1">Welcome Back</h2>
          <p class="text-sm text-textMuted mb-6">Use your campus account to access StudyPal.</p>
          <input type="hidden" name="action" value="login">
          <div class="space-y-4">
            <div>
              <label class="block text-sm text-textDark mb-1.5">Email or Student ID</label>
              <input type="text" name="username" class="auth-input" placeholder="student / lecturer / admin" required>
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Password</label>
              <input type="password" name="password" class="auth-input" placeholder="Enter your password" required>
            </div>
            <button type="submit" class="auth-btn mt-2">Sign In</button>
          </div>
          <div class="flex items-center justify-between mt-4 pt-4 border-t border-border">
            <button type="button" onclick="switchTab('register')" class="text-sm text-primary font-semibold hover:text-primary/80 transition-colors bg-transparent border-0 p-0 cursor-pointer">Create Student Account</button>
            <button type="button" onclick="showPasswordHelp()" class="text-sm text-accent hover:text-accent/80 transition-colors bg-transparent border-0 p-0 cursor-pointer">Forgot Password?</button>
          </div>
        </form>

        <!-- Register Form -->
        <form id="form-register"
              method="post"
              action="${pageContext.request.contextPath}/auth.jsp"
              class="<%= showRegisterForm ? "" : "hidden" %>">
          <h2 class="text-xl font-bold text-textDark mb-1">Create Student Account</h2>
          <p class="text-sm text-textMuted mb-6">Public registration creates a STUDENT account only.</p>
          <div class="space-y-4">
            <div>
              <label class="block text-sm text-textDark mb-1.5">Full Name</label>
              <input type="text" name="fullName" class="auth-input" value="<%= submittedFullName %>" placeholder="Enter your full name" required>
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Username</label>
              <input type="text" name="username" class="auth-input" value="<%= submittedUsername %>" placeholder="Choose a username" required>
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Email</label>
              <input type="email" name="email" class="auth-input" value="<%= submittedEmail %>" placeholder="Enter your email address" required>
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Phone</label>
              <input type="text" name="phone" class="auth-input" value="<%= submittedPhone %>" placeholder="Enter your phone number">
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Password</label>
              <input type="password" name="password" class="auth-input" placeholder="Set your password" required>
            </div>
            <div>
              <label class="block text-sm text-textDark mb-1.5">Confirm Password</label>
              <input type="password" name="passwordConfirm" class="auth-input" placeholder="Re-enter your password" required>
            </div>
            <input type="hidden" name="action" value="register">
            <button type="submit" class="auth-btn mt-2">Create Student Account</button>
          </div>
          <p class="text-xs text-textMuted/70 mt-4 leading-[1.7] text-center border-t border-border pt-4">
            Lecturer and Admin accounts are created by the super administrator, not through public registration.
          </p>
          <div class="text-center mt-3">
            <button type="button" onclick="switchTab('login')" class="text-sm text-primary font-semibold hover:text-primary/80 transition-colors bg-transparent border-0 p-0 cursor-pointer">Back to Sign In</button>
          </div>
        </form>
      </div>
    </div>
  </div>
</main>

<!-- Footer -->
<div class="fixed bottom-0 left-0 w-full py-3 text-center border-t border-border bg-cream/80 backdrop-blur">
  <span class="text-xs text-textMuted/60">StudyPal Campus Console · Course · Task · Progress · Dashboard</span>
</div>

<script>
function switchTab(tab) {
  const loginForm = document.getElementById('form-login');
  const registerForm = document.getElementById('form-register');

  if (tab === 'login') {
    loginForm.classList.remove('hidden');
    registerForm.classList.add('hidden');
  } else {
    registerForm.classList.remove('hidden');
    loginForm.classList.add('hidden');
  }
}
function showPasswordHelp() {
  window.alert('Please contact an administrator to reset your account password. Admins can reset it to the default password on the User Management page.');
}
</script>
<script src="assets/js/app.js"></script>

</body>
</html>

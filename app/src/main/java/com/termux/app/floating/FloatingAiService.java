package com.termux.app.floating;

import android.annotation.SuppressLint;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.shared.termux.TermuxLocaleUtils;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.hafefrock.mcpbase.McpBaseRuntime;
import io.github.hafefrock.mcpbase.ai.AiAgentController;
import io.github.hafefrock.mcpbase.ai.AiChatThread;
import io.github.hafefrock.mcpbase.ai.AiEngineMode;
import io.github.hafefrock.mcpbase.ai.AiMessage;
import io.github.hafefrock.mcpbase.ai.AiMessageRole;
import io.github.hafefrock.mcpbase.ai.AiPendingToolApproval;
import io.github.hafefrock.mcpbase.ai.AiUiState;
import io.github.hafefrock.mcpbase.ai.AiUiStateListener;

/**
 * Outside-APK floating AI window & bubble powered by the same shared {@link AiAgentController}
 * used inside Tab AI of {@link TermuxActivity}.
 */
public class FloatingAiService extends Service {

    public static final String ACTION_SHOW_WINDOW = "com.termux.app.floating_ai.SHOW_WINDOW";
    public static final String ACTION_SHOW_BUBBLE = "com.termux.app.floating_ai.SHOW_BUBBLE";
    public static final String ACTION_HIDE = "com.termux.app.floating_ai.HIDE";

    private static final Pattern SHELL_CODE_PATTERN =
        Pattern.compile("```(?:bash|sh|shell|zsh|termux|console)\\s*\\n([\\s\\S]*?)```", Pattern.CASE_INSENSITIVE);

    private static WeakReference<FloatingAiService> sInstance = new WeakReference<>(null);

    private WindowManager mWindowManager;
    private final Handler mUiHandler = new Handler(Looper.getMainLooper());
    private AiAgentController mAiController;
    private AiUiState mLatestState;

    private View mWindowView;
    private WindowManager.LayoutParams mWindowParams;
    private View mBubbleView;
    private WindowManager.LayoutParams mBubbleParams;

    private TextView mEngineChip;
    private ProgressBar mProgressBar;
    private ScrollView mScrollView;
    private LinearLayout mMessagesContainer;
    private TextView mEmptyText;
    private View mApprovalCard;
    private TextView mApprovalTitle;
    private TextView mApprovalArgs;
    private Button mAllowButton;
    private Button mDenyButton;
    private EditText mInputEditText;
    private Button mSendButton;

    private boolean mFocusable = false;

    private final AiUiStateListener mStateListener = state -> mUiHandler.post(() -> renderState(state));

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(TermuxLocaleUtils.wrapContext(newBase));
    }

    public static boolean isRunning() {
        return sInstance.get() != null;
    }

    public static void showWindow(@NonNull Context context) {
        if (!FloatingTerminalService.canDrawOverlays(context)) return;
        Intent intent = new Intent(context, FloatingAiService.class);
        intent.setAction(ACTION_SHOW_WINDOW);
        context.startService(intent);
    }

    public static void showBubble(@NonNull Context context) {
        if (!FloatingTerminalService.canDrawOverlays(context)) return;
        Intent intent = new Intent(context, FloatingAiService.class);
        intent.setAction(ACTION_SHOW_BUBBLE);
        context.startService(intent);
    }

    public static void hideOverlay(@NonNull Context context) {
        if (!isRunning()) return;
        Intent intent = new Intent(context, FloatingAiService.class);
        intent.setAction(ACTION_HIDE);
        context.startService(intent);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = new WeakReference<>(this);
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        mAiController = McpBaseRuntime.getAiController(this);
        mAiController.addStateListener(mStateListener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!FloatingTerminalService.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent != null ? intent.getAction() : ACTION_SHOW_WINDOW;
        if (ACTION_HIDE.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        } else if (ACTION_SHOW_BUBBLE.equals(action)) {
            showBubbleInternal();
        } else {
            showWindowInternal();
        }
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mAiController != null) {
            mAiController.removeStateListener(mStateListener);
        }
        hideKeyboard();
        removeWindowView();
        removeBubbleView();
        if (sInstance.get() == this) {
            sInstance = new WeakReference<>(null);
        }
    }

    private int getOverlayWindowType() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            : WindowManager.LayoutParams.TYPE_PHONE;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showWindowInternal() {
        removeBubbleView();
        if (mWindowView != null) {
            if (mLatestState != null) renderState(mLatestState);
            return;
        }

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int width = Math.round(Math.min(dm.widthPixels * 0.88f, 350 * dm.density));
        int height = Math.round(Math.min(dm.heightPixels * 0.50f, 380 * dm.density));
        int minW = Math.round(250 * dm.density);
        int minH = Math.round(240 * dm.density);

        mFocusable = false;
        mWindowParams = new WindowManager.LayoutParams(
            width,
            height,
            getOverlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        );
        mWindowParams.gravity = Gravity.TOP | Gravity.START;
        mWindowParams.x = Math.round(14 * dm.density);
        mWindowParams.y = Math.round(72 * dm.density);
        mWindowParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        mWindowView = LayoutInflater.from(this).inflate(R.layout.overlay_floating_ai, null);
        mEngineChip = mWindowView.findViewById(R.id.floating_ai_engine_chip);
        mProgressBar = mWindowView.findViewById(R.id.floating_ai_progress);
        mScrollView = mWindowView.findViewById(R.id.floating_ai_scroll);
        mMessagesContainer = mWindowView.findViewById(R.id.floating_ai_messages_container);
        mEmptyText = mWindowView.findViewById(R.id.floating_ai_empty_text);
        mApprovalCard = mWindowView.findViewById(R.id.floating_ai_approval_card);
        mApprovalTitle = mWindowView.findViewById(R.id.floating_ai_approval_title);
        mApprovalArgs = mWindowView.findViewById(R.id.floating_ai_approval_args);
        mApprovalArgs.setMovementMethod(new android.text.method.ScrollingMovementMethod());
        mAllowButton = mWindowView.findViewById(R.id.floating_ai_allow_button);
        mDenyButton = mWindowView.findViewById(R.id.floating_ai_deny_button);
        mInputEditText = mWindowView.findViewById(R.id.floating_ai_input);
        mSendButton = mWindowView.findViewById(R.id.floating_ai_send_button);

        mInputEditText.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                focusInputAndShowKeyboard();
            }
            return false;
        });

        mWindowView.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_OUTSIDE) {
                setWindowFocusable(false);
            }
            return false;
        });

        setupHeaderAndActions(minW, minH, dm);
        mWindowManager.addView(mWindowView, mWindowParams);
        if (mLatestState != null) {
            renderState(mLatestState);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void setupHeaderAndActions(int minW, int minH, DisplayMetrics dm) {
        View dragHandle = mWindowView.findViewById(R.id.floating_ai_drag_handle);
        dragHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mWindowParams == null || mWindowView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = mWindowParams.x;
                        startY = mWindowParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        mWindowParams.x = Math.max(0, Math.min(dm.widthPixels - mWindowParams.width,
                            startX + Math.round(event.getRawX() - touchX)));
                        mWindowParams.y = Math.max(0, Math.min(dm.heightPixels - mWindowParams.height,
                            startY + Math.round(event.getRawY() - touchY)));
                        mWindowManager.updateViewLayout(mWindowView, mWindowParams);
                        return true;
                }
                return false;
            }
        });

        View resizeHandle = mWindowView.findViewById(R.id.floating_ai_resize_handle);
        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            private int startW, startH;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mWindowParams == null || mWindowView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startW = mWindowParams.width;
                        startH = mWindowParams.height;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int maxW = Math.max(minW, dm.widthPixels - mWindowParams.x);
                        int maxH = Math.max(minH, dm.heightPixels - mWindowParams.y);
                        mWindowParams.width = Math.max(minW, Math.min(maxW, startW + Math.round(event.getRawX() - touchX)));
                        mWindowParams.height = Math.max(minH, Math.min(maxH, startH + Math.round(event.getRawY() - touchY)));
                        mWindowManager.updateViewLayout(mWindowView, mWindowParams);
                        return true;
                }
                return false;
            }
        });

        mEngineChip.setOnClickListener(v -> {
            if (mAiController == null || mLatestState == null) return;
            AiEngineMode next = mLatestState.getConfig().getEngineMode() == AiEngineMode.CLOUD
                ? AiEngineMode.LOCAL
                : AiEngineMode.CLOUD;
            mAiController.setEngineMode(next);
        });

        ImageButton newBtn = mWindowView.findViewById(R.id.floating_ai_new_button);
        newBtn.setOnClickListener(v -> {
            if (mAiController != null) mAiController.createNewThread();
        });

        ImageButton minimizeBtn = mWindowView.findViewById(R.id.floating_ai_minimize_button);
        minimizeBtn.setOnClickListener(v -> showBubbleInternal());

        ImageButton expandBtn = mWindowView.findViewById(R.id.floating_ai_expand_button);
        expandBtn.setOnClickListener(v -> expandToAiTab());

        ImageButton closeBtn = mWindowView.findViewById(R.id.floating_ai_close_button);
        closeBtn.setOnClickListener(v -> stopSelf());

        mAllowButton.setOnClickListener(v -> {
            if (mAiController != null) mAiController.approveToolCall(true);
        });
        mDenyButton.setOnClickListener(v -> {
            if (mAiController != null) mAiController.approveToolCall(false);
        });

        mSendButton.setOnClickListener(v -> {
            if (mAiController == null) return;
            if (mLatestState != null && mLatestState.isGenerating()) {
                mAiController.stopGeneration();
                return;
            }
            String prompt = mInputEditText.getText().toString().trim();
            if (prompt.isEmpty()) return;
            mInputEditText.setText("");
            setWindowFocusable(false);
            mAiController.sendMessage(prompt);
        });
    }

    private void renderState(@NonNull AiUiState state) {
        mLatestState = state;
        if (mWindowView == null) return;

        mEngineChip.setText(state.activeEngineBadge());
        mProgressBar.setVisibility(state.isGenerating() ? View.VISIBLE : View.GONE);
        mSendButton.setText(state.isGenerating() ? R.string.floating_ai_stop : R.string.floating_ai_send);

        AiPendingToolApproval pending = state.getPendingToolApproval();
        if (pending != null) {
            mApprovalCard.setVisibility(View.VISIBLE);
            mApprovalTitle.setText("MCP: " + pending.getToolName());
            mApprovalArgs.setText(pending.getArgumentsJson());
        } else {
            mApprovalCard.setVisibility(View.GONE);
        }

        AiChatThread thread = state.getActiveThread();
        List<AiMessage> messages = thread != null ? thread.getMessages() : java.util.Collections.emptyList();
        mMessagesContainer.removeAllViews();
        if (messages.isEmpty()) {
            mEmptyText.setVisibility(View.VISIBLE);
        } else {
            mEmptyText.setVisibility(View.GONE);
            int start = Math.max(0, messages.size() - 12);
            for (int i = start; i < messages.size(); i++) {
                mMessagesContainer.addView(buildMessageView(messages.get(i)));
            }
            mScrollView.post(() -> mScrollView.fullScroll(View.FOCUS_DOWN));
        }
    }

    @NonNull
    private View buildMessageView(@NonNull AiMessage msg) {
        float density = getResources().getDisplayMetrics().density;
        boolean isUser = msg.getRole() == AiMessageRole.USER;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        int margin = Math.round(5 * density);
        lp.setMargins(isUser ? Math.round(28 * density) : 0, margin, isUser ? 0 : Math.round(14 * density), margin);
        card.setLayoutParams(lp);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(10 * density);
        bg.setColor(msg.isError() ? 0xFF4A1818 : (isUser ? 0xFF142D28 : 0xFF171B1F));
        bg.setStroke(Math.round(1 * density), isUser ? 0xFF3DDBB0 : 0xFF30363D);
        card.setBackground(bg);
        int pad = Math.round(8 * density);
        card.setPadding(pad, pad, pad, pad);

        TextView header = new TextView(this);
        header.setText(isUser ? "Anda" : (msg.getEngineLabel().isEmpty() ? "Cyberorg AI" : msg.getEngineLabel()));
        header.setTextColor(msg.isError() ? 0xFFFF9C9C : 0xFF3DDBB0);
        header.setTextSize(10f);
        card.addView(header);

        TextView body = new TextView(this);
        body.setText(msg.getText());
        body.setTextColor(0xFFF0F6FC);
        body.setTextSize(12f);
        body.setPadding(0, Math.round(3 * density), 0, 0);
        card.addView(body);

        if (!isUser && !msg.getText().isEmpty()) {
            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setGravity(Gravity.END);
            actions.setPadding(0, Math.round(4 * density), 0, 0);

            TextView copyBtn = new TextView(this);
            copyBtn.setText("Salin");
            copyBtn.setTextColor(0xFF58A6FF);
            copyBtn.setTextSize(11f);
            copyBtn.setPadding(Math.round(8 * density), Math.round(3 * density), Math.round(8 * density), Math.round(3 * density));
            copyBtn.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Cyberorg AI", msg.getText()));
                    Toast.makeText(this, "Disalin", Toast.LENGTH_SHORT).show();
                }
            });
            actions.addView(copyBtn);

            Matcher shellMatcher = SHELL_CODE_PATTERN.matcher(msg.getText());
            if (shellMatcher.find()) {
                final String shellCode = shellMatcher.group(1);
                if (shellCode != null && !shellCode.trim().isEmpty()) {
                    TextView runBtn = new TextView(this);
                    runBtn.setText("Jalankan");
                    runBtn.setTextColor(0xFF3DDBB0);
                    runBtn.setTextSize(11f);
                    runBtn.setPadding(Math.round(8 * density), Math.round(3 * density), Math.round(8 * density), Math.round(3 * density));
                    runBtn.setOnClickListener(v -> {
                        if (mAiController != null) {
                            mAiController.runShellCodeInTerminal(shellCode.trim());
                            showBubbleInternal();
                        }
                    });
                    actions.addView(runBtn);
                }
            }
            card.addView(actions);
        }

        return card;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showBubbleInternal() {
        hideKeyboard();
        removeWindowView();
        if (mBubbleView != null) return;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int size = Math.round(54 * dm.density);
        mBubbleParams = new WindowManager.LayoutParams(
            size,
            size,
            getOverlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        );
        mBubbleParams.gravity = Gravity.TOP | Gravity.START;
        mBubbleParams.x = dm.widthPixels - size - Math.round(16 * dm.density);
        mBubbleParams.y = Math.round(210 * dm.density);

        mBubbleView = LayoutInflater.from(this).inflate(R.layout.overlay_floating_ai_bubble, null);
        mBubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (mBubbleParams == null || mBubbleView == null) return false;
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = mBubbleParams.x;
                        startY = mBubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        if (Math.hypot(dx, dy) > 10f) moved = true;
                        mBubbleParams.x = Math.max(0, Math.min(dm.widthPixels - size, startX + Math.round(dx)));
                        mBubbleParams.y = Math.max(0, Math.min(dm.heightPixels - size, startY + Math.round(dy)));
                        mWindowManager.updateViewLayout(mBubbleView, mBubbleParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            showWindowInternal();
                        }
                        return true;
                }
                return false;
            }
        });
        mWindowManager.addView(mBubbleView, mBubbleParams);
    }

    private void expandToAiTab() {
        Intent intent = new Intent(this, TermuxActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
        intent.putExtra(TermuxActivity.EXTRA_OPEN_AI_TAB, true);
        startActivity(intent);
        stopSelf();
    }

    private void focusInputAndShowKeyboard() {
        setWindowFocusable(true);
        mUiHandler.postDelayed(() -> {
            if (mInputEditText == null) return;
            mInputEditText.requestFocus();
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(mInputEditText, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 60);
    }

    private void setWindowFocusable(boolean focusable) {
        if (mWindowView == null || mWindowParams == null || mFocusable == focusable) return;
        mFocusable = focusable;
        if (focusable) {
            mWindowParams.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        } else {
            hideKeyboard();
            mWindowParams.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
        }
        try {
            mWindowManager.updateViewLayout(mWindowView, mWindowParams);
        } catch (Exception ignored) {
        }
    }

    private void hideKeyboard() {
        if (mInputEditText == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(mInputEditText.getWindowToken(), 0);
        }
    }

    private void removeWindowView() {
        if (mWindowView != null && mWindowManager != null) {
            try {
                mWindowManager.removeView(mWindowView);
            } catch (Exception ignored) {
            }
            mWindowView = null;
        }
    }

    private void removeBubbleView() {
        if (mBubbleView != null && mWindowManager != null) {
            try {
                mWindowManager.removeView(mBubbleView);
            } catch (Exception ignored) {
            }
            mBubbleView = null;
        }
    }
}

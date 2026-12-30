package io.spinup;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Pick a workload and profile, approve, watch status. */
public final class RunActivity extends Activity {
    private final List<Workloads> workloads = new ArrayList<>();
    private final List<String> commands = new ArrayList<>();
    private final List<Workloads> commandOwners = new ArrayList<>();
    private final List<List<String>> argvs = new ArrayList<>();
    private Spinner workloadPicker, profilePicker;
    private TextView limits, log;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // No screenshots, and no taps while another app draws over the approval screen.
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().getDecorView().setFilterTouchesWhenObscured(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);
        root.setFitsSystemWindows(true);

        text(root, "Spinup", 28);
        text(root, "Workload", 14);
        workloadPicker = new Spinner(this);
        root.addView(workloadPicker);
        text(root, "Profile", 14);
        profilePicker = new Spinner(this);
        root.addView(profilePicker);
        limits = text(root, "", 14);

        Button run = button(root, "Run");
        log = text(root, "", 14);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        profilePicker.setAdapter(adapter(new String[] {Broker.LINUX, Broker.MODULE, Broker.SIMULATOR}));
        profilePicker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View v, int i, long id) {
                limits.setText(Broker.limitations((String) p.getItemAtPosition(i)));
            }
            public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });

        try {
            load();
        } catch (Exception e) {
            log.setText("Configuration error: " + e.getMessage());
            run.setEnabled(false);
        }

        run.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirm(); }
        });
    }

    private void load() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = getAssets().open("workloads.conf")) {
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        workloads.addAll(Workloads.parse(out.toString("UTF-8")));
        for (Workloads w : workloads) {
            for (List<String> argv : w.allow) {
                commands.add(w.id + ": " + android.text.TextUtils.join(" ", argv) + "\n" + w.image);
                commandOwners.add(w);
                argvs.add(argv);
            }
        }
        workloadPicker.setAdapter(adapter(commands.toArray(new String[0])));
    }

    private void confirm() {
        final int i = workloadPicker.getSelectedItemPosition();
        final String profile = (String) profilePicker.getSelectedItem();
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Run with " + profile + "?")
                .setMessage(commands.get(i) + "\n\n" + Broker.limitations(profile))
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Run", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { start(profile, i); }
                })
                .create();
        dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getWindow().getDecorView().setFilterTouchesWhenObscured(true);
        dialog.show();
    }

    private void start(String profile, int i) {
        log.setText("");
        try {
            String result = Broker.run(profile, commandOwners.get(i), argvs.get(i), new Broker.Status() {
                public void state(String s) { log.append(s + "\n"); }
            });
            log.append("\n" + result);
        } catch (Exception e) {
            log.append("\n" + e.getMessage());
        }
    }

    private ArrayAdapter<String> adapter(String[] items) {
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return a;
    }

    private TextView text(LinearLayout parent, String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        parent.addView(t);
        return t;
    }

    private Button button(LinearLayout parent, String s) {
        Button b = new Button(this);
        b.setText(s);
        parent.addView(b);
        return b;
    }
}

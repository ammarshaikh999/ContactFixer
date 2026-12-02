package com.contactfixer.diagnostic;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telecom.TelecomManager;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.database.Cursor;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int REQUEST_CONTACTS = 101;

    private EditText numberInput;
    private TextView report;
    private Button scanButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        root.setBackgroundColor(0xFFF4F6F8);

        TextView heading = new TextView(this);
        heading.setText("Contact Fixer");
        heading.setTextSize(28);
        heading.setTextColor(0xFF17232D);
        heading.setTypeface(null, 1);
        root.addView(heading);

        TextView intro = new TextView(this);
        intro.setText("Find why a saved caller is appearing as an unknown number.");
        intro.setTextSize(15);
        intro.setTextColor(0xFF52616B);
        LinearLayout.LayoutParams introLp = params();
        introLp.topMargin = dp(8);
        root.addView(intro, introLp);

        TextView label = new TextView(this);
        label.setText("Enter the number shown in your recent calls");
        label.setTextSize(14);
        label.setTextColor(0xFF17232D);
        LinearLayout.LayoutParams labelLp = params();
        labelLp.topMargin = dp(22);
        root.addView(label, labelLp);

        numberInput = new EditText(this);
        numberInput.setSingleLine(true);
        numberInput.setTextSize(17);
        numberInput.setHint("e.g. 0315 1234567 or +92 315 1234567");
        numberInput.setInputType(3);
        root.addView(numberInput, params());

        scanButton = new Button(this);
        scanButton.setText("SOLVE PROBLEM — SCAN NUMBER");
        LinearLayout.LayoutParams scanLp = params();
        scanLp.topMargin = dp(12);
        root.addView(scanButton, scanLp);

        Button defaults = new Button(this);
        defaults.setText("Check default Phone app");
        root.addView(defaults, params());

        Button permissions = new Button(this);
        permissions.setText("Open Contact Fixer permissions");
        root.addView(permissions, params());

        report = new TextView(this);
        report.setTextSize(14);
        report.setTextColor(0xFF1D2930);
        report.setTextIsSelectable(true);
        report.setPadding(0, dp(22), 0, dp(12));
        report.setText("How to use:\n1. Open your Phone app's recent calls.\n2. Copy or type the number that appeared without a name.\n3. Return here and tap SCAN NUMBER.\n\nThe scan checks your saved contacts and Android's contact lookup on this phone. It does not read your call history.");
        root.addView(report, params());

        ScrollView scroller = new ScrollView(this);
        scroller.addView(root);
        setContentView(scroller);

        scanButton.setOnClickListener(v -> requestContactsThenScan());
        defaults.setOnClickListener(v -> openDefaultApps());
        permissions.setOnClickListener(v -> openPermissions());
    }

    private void requestContactsThenScan() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQUEST_CONTACTS);
        } else {
            runScan();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CONTACTS) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                runScan();
            } else {
                report.setText("Contacts permission was not granted. Open this app's permissions, allow Contacts, return here and scan again.");
            }
        }
    }

    private void runScan() {
        String raw = numberInput.getText().toString().trim();
        String queryNumber = normalize(raw);
        if (queryNumber.isEmpty() || queryNumber.length() < 7) {
            report.setText("Please enter a valid phone number from your recent calls, then scan again.");
            return;
        }

        scanButton.setEnabled(false);
        StringBuilder result = new StringBuilder();
        result.append("CONTACT FIXER — SCAN REPORT\n");
        result.append("============================\n\n");

        Map<String, Set<String>> saved = new HashMap<>();
        int rows = readContacts(saved);
        String key = normalize(raw);
        Set<String> matchedNames = saved.get(key);

        String providerName = lookupName(raw);

        result.append("Contacts permission: ALLOWED\n");
        result.append("Saved phone-number entries: ").append(rows).append("\n");
        result.append("Unique normalized numbers: ").append(saved.size()).append("\n");
        result.append("Duplicate-number groups: ").append(countDuplicateGroups(saved)).append("\n");
        result.append("Number checked: ").append(mask(raw)).append("\n\n");

        if (matchedNames != null && !matchedNames.isEmpty()) {
            result.append("SAVED CONTACT MATCH: YES\n");
            result.append("Contact name(s): ").append(joinNames(matchedNames)).append("\n");
        } else {
            result.append("SAVED CONTACT MATCH: NO\n");
            result.append("No exact match after basic Pakistan mobile-number normalization.\n");
        }

        result.append("ANDROID PHONELOOKUP: ");
        if (providerName != null) {
            result.append("FOUND — ").append(providerName).append("\n");
        } else {
            result.append("NO MATCH\n");
        }

        result.append("\nDIAGNOSIS\n---------\n");
        if (matchedNames != null && !matchedNames.isEmpty() && providerName != null) {
            result.append("Android's contact database can resolve this number to a saved name. If the Phone app still shows only the number, the evidence points to the Phone app's caller display/cache or the phone software, rather than a missing contact.\n");
        } else if (matchedNames != null && !matchedNames.isEmpty()) {
            result.append("The saved contacts list contains this number, but Android PhoneLookup did not return a name. This points to a contacts-provider/index or number-format issue. Check whether this contact is stored on the device or synced and whether the number has extra digits or an extension.\n");
        } else if (providerName != null) {
            result.append("Android PhoneLookup found a contact, but the app's normalized exact-number comparison did not. This suggests a formatting difference. Compare the saved number with the number shown in recent calls.\n");
        } else {
            result.append("This number was not found by the saved-contacts scan or Android PhoneLookup. Check that the correct number is saved and visible in the Contacts app, including the country code.\n");
        }

        result.append("\nDEFAULT PHONE APP\n------------------\n");
        result.append("Android-reported default dialer: ").append(getDefaultDialer()).append("\n");

        result.append("\nNEXT STEPS\n-----------\n");
        result.append("1. If PhoneLookup FOUND the name, update the Phone app and clear only its cache (not its data), then test again.\n");
        result.append("2. If PhoneLookup says NO MATCH, correct the saved number or contact visibility/sync first.\n");
        result.append("3. If the caller withholds their number, Android cannot match it to a saved contact.\n");

        result.append("\nPRIVACY\n-------\n");
        result.append("The scan runs locally. The app has no Internet permission and does not upload contacts or the number entered.");
        report.setText(result.toString());
        scanButton.setEnabled(true);
    }

    private int readContacts(Map<String, Set<String>> saved) {
        int rows = 0;
        try (Cursor cursor = getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                null, null, null)) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    rows++;
                    String name = cursor.getString(0);
                    String number = cursor.getString(1);
                    String normalized = normalize(number);
                    if (normalized.isEmpty()) continue;
                    Set<String> names = saved.get(normalized);
                    if (names == null) {
                        names = new HashSet<>();
                        saved.put(normalized, names);
                    }
                    names.add(name == null || name.trim().isEmpty() ? "(unnamed contact)" : name.trim());
                }
            }
        } catch (Exception ignored) {
        }
        return rows;
    }

    private String lookupName(String number) {
        Cursor cursor = null;
        try {
            Uri uri = Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number));
            cursor = getContentResolver().query(
                    uri,
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String found = cursor.getString(0);
                if (found != null && !found.trim().isEmpty()) return found.trim();
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private String getDefaultDialer() {
        try {
            TelecomManager telecom = (TelecomManager) getSystemService(TELECOM_SERVICE);
            if (telecom == null) return "Unavailable";
            String pkg = telecom.getDefaultDialerPackage();
            return pkg == null ? "Not reported" : pkg;
        } catch (Exception e) {
            return "Could not read";
        }
    }

    private String normalize(String value) {
        if (value == null) return "";
        String digits = value.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) digits = digits.substring(2);
        if (digits.startsWith("0") && digits.length() == 11) {
            digits = "92" + digits.substring(1);
        } else if (digits.length() == 10 && digits.startsWith("3")) {
            digits = "92" + digits;
        }
        return digits;
    }

    private int countDuplicateGroups(Map<String, Set<String>> saved) {
        int count = 0;
        for (Set<String> names : saved.values()) if (names.size() > 1) count++;
        return count;
    }

    private String joinNames(Set<String> names) {
        StringBuilder joined = new StringBuilder();
        for (String name : names) {
            if (joined.length() > 0) joined.append(", ");
            joined.append(name);
        }
        return joined.toString();
    }

    private String mask(String value) {
        String digits = value == null ? "" : value.replaceAll("[^0-9]", "");
        return digits.length() <= 4 ? "••••" : "•••• " + digits.substring(digits.length() - 4);
    }

    private void openDefaultApps() {
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
        } catch (Exception e) {
            report.setText("Open Settings > Apps > Default apps > Phone app.");
        }
    }

    private void openPermissions() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private LinearLayout.LayoutParams params() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}

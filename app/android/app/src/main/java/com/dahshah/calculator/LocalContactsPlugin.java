package com.dahshah.calculator;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import android.Manifest;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.provider.ContactsContract;
import com.getcapacitor.JSArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.pdf.PdfDocument;
import android.os.Environment;
import android.os.Build;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Base64;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.util.Date;
import java.text.SimpleDateFormat;
import org.json.JSONObject;
import android.content.ClipData;

@CapacitorPlugin(
    name = "LocalContacts",
    permissions = {
        @Permission(
            alias = "contacts",
            strings = { Manifest.permission.READ_CONTACTS }
        ),
        @Permission(
            alias = "storage",
            strings = { Manifest.permission.WRITE_EXTERNAL_STORAGE }
        )
    }
)
public class LocalContactsPlugin extends Plugin {

    @PluginMethod
    public void getLocalAndSimContacts(PluginCall call) {
        if (getPermissionState("contacts") != com.getcapacitor.PermissionState.GRANTED) {
            requestPermissionForAlias("contacts", call, "contactsCallback");
            return;
        }
        fetchContacts(call);
    }

    @com.getcapacitor.annotation.PermissionCallback
    private void contactsCallback(PluginCall call) {
        if (getPermissionState("contacts") == com.getcapacitor.PermissionState.GRANTED) {
            fetchContacts(call);
        } else {
            call.reject("Permission denied to read contacts");
        }
    }

    private void fetchContacts(PluginCall call) {
        new Thread(() -> {
            JSArray contactsArr = new JSArray();
            try {
                ContentResolver cr = getContext().getContentResolver();

                String[] projection = new String[] {
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.RawContacts.ACCOUNT_TYPE
                };

                Cursor cursor = cr.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
                );

                if (cursor != null) {
                    try {
                        int nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME);
                        int numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER);
                        int accountTypeIndex = cursor.getColumnIndex(ContactsContract.RawContacts.ACCOUNT_TYPE);

                        while (cursor.moveToNext()) {
                            String name = nameIndex >= 0 ? cursor.getString(nameIndex) : null;
                            String number = numberIndex >= 0 ? cursor.getString(numberIndex) : null;
                            String accountType = accountTypeIndex >= 0 ? cursor.getString(accountTypeIndex) : null;

                            boolean isLocalOrSim = true;
                            if (accountType != null) {
                                String lower = accountType.toLowerCase();
                                if (lower.contains("google") || lower.contains("whatsapp") ||
                                    lower.contains("facebook") || lower.contains("telegram") ||
                                    lower.contains("exchange") || lower.contains("cloud") ||
                                    lower.contains("skype") || lower.contains("outlook") ||
                                    lower.contains("hotmail")) {
                                    isLocalOrSim = false;
                                }
                            }

                            if (isLocalOrSim && name != null && number != null) {
                                JSObject c = new JSObject();
                                c.put("name", name);
                                c.put("phone", number);
                                contactsArr.put(c);
                            }
                        }
                    } finally {
                        cursor.close();
                    }
                }

                JSObject result = new JSObject();
                result.put("contacts", contactsArr);
                call.resolve(result);
            } catch (Exception e) {
                call.reject("فشل استيراد جهات الاتصال: " + e.getMessage());
            }
        }).start();
    }

    @PluginMethod
    public void generatePdfReport(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            getPermissionState("storage") != com.getcapacitor.PermissionState.GRANTED) {
            requestPermissionForAlias("storage", call, "pdfStorageCallback");
            return;
        }
        runGeneratePdfReport(call);
    }

    @com.getcapacitor.annotation.PermissionCallback
    private void pdfStorageCallback(PluginCall call) {
        if (getPermissionState("storage") == com.getcapacitor.PermissionState.GRANTED) {
            runGeneratePdfReport(call);
        } else {
            call.reject("تم رفض إذن التخزين لحفظ ملف PDF في مجلد التنزيلات");
        }
    }

    private void runGeneratePdfReport(PluginCall call) {
        final String reportType = call.getString("reportType", "weekly");
        final String startDate = call.getString("startDate", "");
        final String endDate = call.getString("endDate", "");
        final String distributorName = call.getString("distributorName", "موزع تجريبي");
        final String networkName = call.getString("networkName", "شبكة الدحشة اللاسلكية");

        final JSArray cardSales = call.getArray("cardSales");
        final JSArray groceriesPerformance = call.getArray("groceriesPerformance");
        final JSArray newGroceries = call.getArray("newGroceries");
        final JSArray inactiveGroceries = call.getArray("inactiveGroceries");
        final JSObject rawFinancials = call.getObject("financials");
        final JSObject financials = rawFinancials != null ? rawFinancials : new JSObject();

        new Thread(() -> {
            PdfDocument document = new PdfDocument();
            String currentTimestamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());

        try {
            int totalGroceries = groceriesPerformance != null ? groceriesPerformance.length() : 0;
            int rowsPerGroceryPage = 24;
            int groceryPagesCount = Math.max(1, (int) Math.ceil((double) totalGroceries / rowsPerGroceryPage));
            int totalPagesCount = 1 + groceryPagesCount + 1;

            long sum100 = 0, sum200 = 0, sum250 = 0, sum300 = 0, sum500 = 0, sumTotal = 0;
            if (groceriesPerformance != null) {
                for (int i = 0; i < groceriesPerformance.length(); i++) {
                    JSONObject item = groceriesPerformance.getJSONObject(i);
                    sum100 += item.optLong("q100", 0);
                    sum200 += item.optLong("q200", 0);
                    sum250 += item.optLong("q250", 0);
                    sum300 += item.optLong("q300", 0);
                    sum500 += item.optLong("q500", 0);
                    sumTotal += item.optLong("total", 0);
                }
            }

            // ==========================================
            // PAGE 1: Card Sales Summary (ملخص مبيعات الكروت)
            // ==========================================
            PdfDocument.PageInfo pageInfo1 = new PdfDocument.PageInfo.Builder(595, 842, 1).create();
            PdfDocument.Page page1 = document.startPage(pageInfo1);
            Canvas canvas1 = page1.getCanvas();

            // Background & Double Borders
            canvas1.drawColor(Color.WHITE);
            Paint paint = new Paint();
            paint.setAntiAlias(true);

            paint.setColor(Color.rgb(15, 23, 42)); // Slate 900
            paint.setStrokeWidth(2.5f);
            paint.setStyle(Paint.Style.STROKE);
            canvas1.drawRect(20, 20, 575, 822, paint);

            paint.setColor(Color.rgb(100, 116, 139)); // Slate 500
            paint.setStrokeWidth(0.5f);
            canvas1.drawRect(25, 25, 570, 817, paint);

            paint.setStyle(Paint.Style.FILL);

            // Title block
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setTextSize(20);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            String titleText = "تقرير مبيعات الكروت الموحد - " + (reportType.equals("weekly") ? "أسبوعي" : "شهري");
            canvas1.drawText(titleText, 595 / 2, 70, paint);

            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setColor(Color.rgb(51, 65, 85));
            canvas1.drawText("الموزع المعتمد: " + distributorName + "  |  اسم الشبكة: " + networkName, 595 / 2, 95, paint);

            paint.setTextSize(9);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(100, 116, 139));
            String dateRangeText = "الفترة الزمنية: من " + startDate + " إلى " + endDate + "  |  تاريخ الطباعة: " + currentTimestamp;
            canvas1.drawText(dateRangeText, 595 / 2, 115, paint);

            // Separator
            paint.setColor(Color.rgb(203, 213, 225));
            paint.setStrokeWidth(1.2f);
            canvas1.drawLine(35, 130, 560, 130, paint);

            // Card Sales Table
            float tableY = 155;
            paint.setColor(Color.rgb(241, 245, 249)); // Header bg
            canvas1.drawRect(35, tableY, 560, tableY + 30, paint);

            paint.setColor(Color.rgb(148, 163, 184)); // Border
            paint.setStrokeWidth(1);
            paint.setStyle(Paint.Style.STROKE);
            canvas1.drawRect(35, tableY, 560, tableY + 30, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setTextSize(10);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

            // Right column headers
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas1.drawText("فئة الكرت الكلية", 540, tableY + 19, paint);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas1.drawText("الكمية المباعة (كرت)", 297, tableY + 19, paint);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas1.drawText("إجمالي المبيعات (ريال)", 55, tableY + 19, paint);

            float currentY = tableY + 30;
            float rowHeight = 32;
            long totalQty = 0;
            long totalRev = 0;

            if (cardSales != null) {
                for (int i = 0; i < cardSales.length(); i++) {
                    JSONObject item = cardSales.getJSONObject(i);
                    String label = item.getString("label");
                    long qty = item.getLong("quantity");
                    long total = item.getLong("total");

                    totalQty += qty;
                    totalRev += total;

                    if (i % 2 == 1) {
                        paint.setColor(Color.rgb(248, 250, 252));
                        canvas1.drawRect(35, currentY, 560, currentY + rowHeight, paint);
                    }

                    paint.setColor(Color.rgb(226, 232, 240));
                    paint.setStrokeWidth(0.5f);
                    canvas1.drawLine(35, currentY + rowHeight, 560, currentY + rowHeight, paint);

                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.rgb(15, 23, 42));
                    paint.setTextSize(10);
                    paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));

                    paint.setTextAlign(Paint.Align.RIGHT);
                    canvas1.drawText(label, 540, currentY + 20, paint);

                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas1.drawText(String.valueOf(qty), 297, currentY + 20, paint);

                    paint.setTextAlign(Paint.Align.LEFT);
                    canvas1.drawText(String.format("%,d ريال", total), 55, currentY + 20, paint);

                    currentY += rowHeight;
                }
            }

            // Totals Row Page 1
            paint.setColor(Color.rgb(241, 245, 249));
            canvas1.drawRect(35, currentY, 560, currentY + 35, paint);

            paint.setColor(Color.rgb(71, 85, 105));
            paint.setStrokeWidth(1);
            paint.setStyle(Paint.Style.STROKE);
            canvas1.drawRect(35, currentY, 560, currentY + 35, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

            paint.setTextAlign(Paint.Align.RIGHT);
            canvas1.drawText("الإجـمـالـي العـام لكروت الفترة:", 540, currentY + 22, paint);

            paint.setTextAlign(Paint.Align.CENTER);
            canvas1.drawText(String.valueOf(totalQty), 297, currentY + 22, paint);

            paint.setTextAlign(Paint.Align.LEFT);
            canvas1.drawText(String.format("%,d ريال", totalRev), 55, currentY + 22, paint);

            // Footer Page 1
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(8);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(148, 163, 184));
            canvas1.drawText("صفحة 1 من " + totalPagesCount, 595 / 2, 805, paint);

            document.finishPage(page1);

            // ==========================================
            // PAGES 2..N: Detailed Grocery Performance Table (Multi-page)
            // ==========================================
            for (int gPage = 0; gPage < groceryPagesCount; gPage++) {
                int currentPageNumber = 2 + gPage;
                PdfDocument.PageInfo pageInfo2 = new PdfDocument.PageInfo.Builder(595, 842, currentPageNumber).create();
                PdfDocument.Page page2 = document.startPage(pageInfo2);
                Canvas canvas2 = page2.getCanvas();

                canvas2.drawColor(Color.WHITE);
                paint.setColor(Color.rgb(15, 23, 42));
                paint.setStrokeWidth(2.5f);
                paint.setStyle(Paint.Style.STROKE);
                canvas2.drawRect(20, 20, 575, 822, paint);

                paint.setColor(Color.rgb(100, 116, 139));
                paint.setStrokeWidth(0.5f);
                canvas2.drawRect(25, 25, 570, 817, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(15, 23, 42));
                paint.setTextSize(18);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                paint.setTextAlign(Paint.Align.CENTER);
                String gTitle = groceryPagesCount > 1
                    ? "جدول أداء البقالات والعملاء التفصيلي (" + (gPage + 1) + "/" + groceryPagesCount + ")"
                    : "جدول أداء البقالات والعملاء التفصيلي";
                canvas2.drawText(gTitle, 595 / 2, 70, paint);

                paint.setTextSize(9);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                paint.setColor(Color.rgb(100, 116, 139));
                canvas2.drawText("الفترة الزمنية: من " + startDate + " إلى " + endDate + "  |  مرتبة تنازلياً حسب قيمة المبيعات المباشرة للعميل", 595 / 2, 90, paint);

                // Separator
                paint.setColor(Color.rgb(203, 213, 225));
                paint.setStrokeWidth(1.2f);
                canvas2.drawLine(35, 105, 560, 105, paint);

                // Table Headers
                float table2Y = 120;
                paint.setColor(Color.rgb(241, 245, 249));
                canvas2.drawRect(35, table2Y, 560, table2Y + 28, paint);

                paint.setColor(Color.rgb(148, 163, 184));
                paint.setStrokeWidth(1);
                paint.setStyle(Paint.Style.STROKE);
                canvas2.drawRect(35, table2Y, 560, table2Y + 28, paint);

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(15, 23, 42));
                paint.setTextSize(9);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

                // Columns layout (RTL alignment)
                paint.setTextAlign(Paint.Align.RIGHT);
                canvas2.drawText("اسم البقالة / العميل", 545, table2Y + 18, paint);

                paint.setTextAlign(Paint.Align.CENTER);
                canvas2.drawText("100", 370, table2Y + 18, paint);
                canvas2.drawText("200", 320, table2Y + 18, paint);
                canvas2.drawText("250", 270, table2Y + 18, paint);
                canvas2.drawText("300", 220, table2Y + 18, paint);
                canvas2.drawText("500", 170, table2Y + 18, paint);

                paint.setTextAlign(Paint.Align.LEFT);
                canvas2.drawText("المبلغ الإجمالي", 50, table2Y + 18, paint);

                float current2Y = table2Y + 28;
                float row2Height = 24;

                int startIdx = gPage * rowsPerGroceryPage;
                int endIdx = Math.min(startIdx + rowsPerGroceryPage, totalGroceries);

                if (groceriesPerformance != null) {
                    for (int i = startIdx; i < endIdx; i++) {
                        JSONObject item = groceriesPerformance.getJSONObject(i);
                        String name = item.getString("name");
                        boolean isPro = item.optBoolean("isPro", false);
                        long q100 = item.optLong("q100", 0);
                        long q200 = item.optLong("q200", 0);
                        long q250 = item.optLong("q250", 0);
                        long q300 = item.optLong("q300", 0);
                        long q500 = item.optLong("q500", 0);
                        long total = item.optLong("total", 0);

                        if (i % 2 == 1) {
                            paint.setColor(Color.rgb(248, 250, 252));
                            canvas2.drawRect(35, current2Y, 560, current2Y + row2Height, paint);
                        }

                        paint.setColor(Color.rgb(226, 232, 240));
                        paint.setStrokeWidth(0.5f);
                        canvas2.drawLine(35, current2Y + row2Height, 560, current2Y + row2Height, paint);

                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.rgb(15, 23, 42));
                        paint.setTextSize(9);

                        paint.setTextAlign(Paint.Align.RIGHT);
                        if (isPro) {
                            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                            canvas2.drawText("⭐ " + name + " [PRO]", 545, current2Y + 16, paint);
                        } else {
                            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                            canvas2.drawText(name, 545, current2Y + 16, paint);
                        }

                        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                        paint.setTextAlign(Paint.Align.CENTER);
                        canvas2.drawText(q100 > 0 ? String.valueOf(q100) : "-", 370, current2Y + 16, paint);
                        canvas2.drawText(q200 > 0 ? String.valueOf(q200) : "-", 320, current2Y + 16, paint);
                        canvas2.drawText(q250 > 0 ? String.valueOf(q250) : "-", 270, current2Y + 16, paint);
                        canvas2.drawText(q300 > 0 ? String.valueOf(q300) : "-", 220, current2Y + 16, paint);
                        canvas2.drawText(q500 > 0 ? String.valueOf(q500) : "-", 170, current2Y + 16, paint);

                        paint.setTextAlign(Paint.Align.LEFT);
                        paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
                        canvas2.drawText(String.format("%,d ريال", total), 50, current2Y + 16, paint);

                        current2Y += row2Height;
                    }
                }

                // Draw Totals Row on the last grocery page
                if (gPage == groceryPagesCount - 1) {
                    paint.setColor(Color.rgb(241, 245, 249));
                    canvas2.drawRect(35, current2Y, 560, current2Y + 30, paint);

                    paint.setColor(Color.rgb(71, 85, 105));
                    paint.setStrokeWidth(1);
                    paint.setStyle(Paint.Style.STROKE);
                    canvas2.drawRect(35, current2Y, 560, current2Y + 30, paint);

                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.rgb(15, 23, 42));
                    paint.setTextSize(9);
                    paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

                    paint.setTextAlign(Paint.Align.RIGHT);
                    canvas2.drawText("إجمالي المسحوبات للبقالات:", 545, current2Y + 18, paint);

                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas2.drawText(String.valueOf(sum100), 370, current2Y + 18, paint);
                    canvas2.drawText(String.valueOf(sum200), 320, current2Y + 18, paint);
                    canvas2.drawText(String.valueOf(sum250), 270, current2Y + 18, paint);
                    canvas2.drawText(String.valueOf(sum300), 220, current2Y + 18, paint);
                    canvas2.drawText(String.valueOf(sum500), 170, current2Y + 18, paint);

                    paint.setTextAlign(Paint.Align.LEFT);
                    canvas2.drawText(String.format("%,d ريال", sumTotal), 50, current2Y + 18, paint);
                }

                // Footer Grocery Page
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(8);
                paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
                paint.setColor(Color.rgb(148, 163, 184));
                canvas2.drawText("صفحة " + currentPageNumber + " من " + totalPagesCount, 595 / 2, 805, paint);

                document.finishPage(page2);
            }

            // ==========================================
            // FINAL PAGE: Insights & Financial Metrics Dashboard
            // ==========================================
            PdfDocument.PageInfo pageInfo3 = new PdfDocument.PageInfo.Builder(595, 842, totalPagesCount).create();
            PdfDocument.Page page3 = document.startPage(pageInfo3);
            Canvas canvas3 = page3.getCanvas();

            canvas3.drawColor(Color.WHITE);
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setStrokeWidth(2.5f);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(20, 20, 575, 822, paint);

            paint.setColor(Color.rgb(100, 116, 139));
            paint.setStrokeWidth(0.5f);
            canvas3.drawRect(25, 25, 570, 817, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setTextSize(18);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas3.drawText("لوحة المؤشرات والتحليلات والمالية العامة", 595 / 2, 70, paint);

            paint.setTextSize(9);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(100, 116, 139));
            canvas3.drawText("الفترة الزمنية: من " + startDate + " إلى " + endDate + "  |  تحليلات الركود والتأسيس ومؤشرات الكفاءة", 595 / 2, 90, paint);

            // Separator
            paint.setColor(Color.rgb(203, 213, 225));
            paint.setStrokeWidth(1.2f);
            canvas3.drawLine(35, 105, 560, 105, paint);

            // 1. New Groceries Box
            float sec1Y = 120;
            paint.setColor(Color.rgb(248, 250, 252));
            canvas3.drawRect(35, sec1Y, 560, sec1Y + 130, paint);
            paint.setColor(Color.rgb(226, 232, 240));
            paint.setStrokeWidth(1);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(35, sec1Y, 560, sec1Y + 130, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(37, 99, 235)); // Blue 600
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("✨ البقالات والعملاء المشتركون حديثاً في الفترة (العملاء الجدد):", 545, sec1Y + 22, paint);

            paint.setTextSize(10);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(51, 65, 85));

            float item1Y = sec1Y + 45;
            if (newGroceries == null || newGroceries.length() == 0) {
                canvas3.drawText("لم يتم رصد أو تسجيل أي بقالات جديدة في هذا النطاق الزمني.", 545, item1Y, paint);
            } else {
                int maxNew = Math.min(newGroceries.length(), 3);
                for (int i = 0; i < maxNew; i++) {
                    canvas3.drawText("• " + newGroceries.getString(i) + " (تم تأسيس الحساب وبدء النشاط)", 545, item1Y, paint);
                    item1Y += 19;
                }
                if (newGroceries.length() > maxNew) {
                    paint.setColor(Color.rgb(37, 99, 235));
                    canvas3.drawText("... وغيرها (+" + (newGroceries.length() - maxNew) + " بقالات جديدة أخرى)", 545, item1Y, paint);
                }
            }

            // 2. Inactive Groceries Box
            float sec2Y = 265;
            paint.setColor(Color.rgb(254, 242, 242)); // Light red
            canvas3.drawRect(35, sec2Y, 560, sec2Y + 140, paint);
            paint.setColor(Color.rgb(252, 165, 165));
            paint.setStrokeWidth(1);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(35, sec2Y, 560, sec2Y + 140, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(220, 38, 38)); // Red 600
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("⚠️ تنبيهات الركود (بقالات بدون فواتير أو سداد منذ 5 أيام أو أكثر):", 545, sec2Y + 22, paint);

            paint.setTextSize(10);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(51, 65, 85));

            float item2Y = sec2Y + 45;
            if (inactiveGroceries == null || inactiveGroceries.length() == 0) {
                paint.setColor(Color.rgb(22, 163, 74)); // Green 600
                canvas3.drawText("رائع! لا يوجد أي ركود، كل البقالات والعملاء لديهم عمليات مستمرة.", 545, item2Y, paint);
            } else {
                int maxInactive = Math.min(inactiveGroceries.length(), 3);
                for (int i = 0; i < maxInactive; i++) {
                    canvas3.drawText("• " + inactiveGroceries.getString(i), 545, item2Y, paint);
                    item2Y += 19;
                }
                if (inactiveGroceries.length() > maxInactive) {
                    paint.setColor(Color.rgb(220, 38, 38));
                    canvas3.drawText("... وغيرها (+" + (inactiveGroceries.length() - maxInactive) + " بقالات خاملة أخرى)", 545, item2Y, paint);
                }
            }

            // 3. Financial Summary Box (Total Sales, Total Collected, Total Debt)
            float sec3Y = 420;
            paint.setColor(Color.rgb(241, 245, 249)); // Slate 100 bg
            canvas3.drawRect(35, sec3Y, 560, sec3Y + 310, paint);
            paint.setColor(Color.rgb(71, 85, 105)); // Slate 600 border
            paint.setStrokeWidth(1.2f);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(35, sec3Y, 560, sec3Y + 310, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(15, 23, 42));
            paint.setTextSize(13);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("📊 الملخص المالي والتحليلي العام للفترة:", 545, sec3Y + 28, paint);

            long totalSales = financials.optLong("totalSales", 0);
            long totalCollected = financials.optLong("totalCollected", 0);
            long totalDebt = financials.optLong("totalDebt", 0);

            // Total Sales Sub-Card
            float subCardY = sec3Y + 50;
            paint.setColor(Color.WHITE);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);
            paint.setColor(Color.rgb(203, 213, 225));
            paint.setStrokeWidth(0.8f);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(30, 41, 59));
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("إجمالي قيمة المبيعات خلال الفترة (ريال يمني)", 525, subCardY + 24, paint);
            paint.setColor(Color.rgb(37, 99, 235)); // Blue 600
            paint.setTextSize(18);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas3.drawText(String.format("%,d ريال", totalSales), 75, subCardY + 44, paint);

            // Total Collected Sub-Card
            subCardY += 75;
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);
            paint.setColor(Color.rgb(203, 213, 225));
            paint.setStrokeWidth(0.8f);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(30, 41, 59));
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("إجمالي المبالغ المحصلة والمقبوضة (سداد فوري + آجل)", 525, subCardY + 24, paint);
            paint.setColor(Color.rgb(22, 163, 74)); // Green 600
            paint.setTextSize(18);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas3.drawText(String.format("%,d ريال", totalCollected), 75, subCardY + 44, paint);

            // Total Debt Sub-Card
            subCardY += 75;
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);
            paint.setColor(Color.rgb(203, 213, 225));
            paint.setStrokeWidth(0.8f);
            paint.setStyle(Paint.Style.STROKE);
            canvas3.drawRect(55, subCardY, 540, subCardY + 65, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(30, 41, 59));
            paint.setTextSize(11);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            paint.setTextAlign(Paint.Align.RIGHT);
            canvas3.drawText("إجمالي المديونية الجديدة المستحقة للفترة", 525, subCardY + 24, paint);
            paint.setColor(Color.rgb(220, 38, 38)); // Red 600
            paint.setTextSize(18);
            paint.setTextAlign(Paint.Align.LEFT);
            canvas3.drawText(String.format("%,d ريال", totalDebt), 75, subCardY + 44, paint);

            // Footer Final Page
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(8);
            paint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            paint.setColor(Color.rgb(148, 163, 184));
            canvas3.drawText("صفحة " + totalPagesCount + " من " + totalPagesCount, 595 / 2, 805, paint);

            document.finishPage(page3);

            // Save Document to Downloads via Scoped Storage
            String formatName = reportType.equals("weekly") ? "أسبوعي" : "شهري";
            String fileDate = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
            String fileName = "تقرير_حسابي_" + formatName + "_" + fileDate + ".pdf";

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentResolver resolver = getContext().getContentResolver();
                    ContentValues contentValues = new ContentValues();
                    contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
                    contentValues.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                    contentValues.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);

                    Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues);
                    if (uri != null) {
                        try (OutputStream outputStream = resolver.openOutputStream(uri)) {
                            if (outputStream == null) {
                                resolver.delete(uri, null, null);
                                call.reject("تعذر فتح مجرى الكتابة لملف الـ PDF في التنزيلات");
                                return;
                            }
                            document.writeTo(outputStream);
                            JSObject pdfResult = new JSObject();
                            pdfResult.put("success", true);
                            pdfResult.put("fileName", fileName);
                            call.resolve(pdfResult);
                        } catch (IOException e) {
                            resolver.delete(uri, null, null);
                            call.reject("خطأ أثناء كتابة ملف الـ PDF إلى التنزيلات: " + e.getMessage());
                        }
                    } else {
                        call.reject("تعذر إدراج سجل MediaStore لملف الـ PDF");
                    }
                } else {
                    File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                    if (!downloadsDir.exists()) {
                        downloadsDir.mkdirs();
                    }
                    File pdfFile = new File(downloadsDir, fileName);
                    try (FileOutputStream fos = new FileOutputStream(pdfFile)) {
                        document.writeTo(fos);
                        JSObject pdfResult = new JSObject();
                        pdfResult.put("success", true);
                        pdfResult.put("fileName", fileName);
                        call.resolve(pdfResult);
                    } catch (IOException e) {
                        call.reject("خطأ في كتابة ملف الـ PDF إلى وحدة التخزين: " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                call.reject("فشل توليد التقرير بنجاح: " + e.getMessage());
            } finally {
                document.close();
            }
        }).start();
    }

    @PluginMethod
    public void shareText(PluginCall call) {
        String text = call.getString("text", "");
        String title = call.getString("title", "مشاركة الفاتورة");
        if (text == null || text.isEmpty()) {
            call.reject("لا يوجد نص للمشاركة");
            return;
        }
        try {
            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(Intent.EXTRA_SUBJECT, title);
            sendIntent.putExtra(Intent.EXTRA_TEXT, text);
            Intent shareIntent = Intent.createChooser(sendIntent, title);
            shareIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (getActivity() != null) {
                getActivity().startActivity(shareIntent);
            } else {
                getContext().startActivity(shareIntent);
            }
            JSObject res = new JSObject();
            res.put("success", true);
            call.resolve(res);
        } catch (Exception e) {
            call.reject("فشل مشاركة النص: " + e.getMessage());
        }
    }

    @PluginMethod
    public void shareFile(PluginCall call) {
        String fileName = call.getString("fileName", "invoice.pdf");
        String base64Data = call.getString("base64Data", "");
        String mimeType = call.getString("mimeType", "application/pdf");
        String title = call.getString("title", "مشاركة ملف الفاتورة");
        String text = call.getString("text", "");

        if (base64Data == null || base64Data.isEmpty()) {
            call.reject("لا توجد بيانات للملف");
            return;
        }

        try {
            String cleanBase64 = base64Data;
            int commaIdx = cleanBase64.indexOf(";base64,");
            if (commaIdx >= 0) {
                cleanBase64 = cleanBase64.substring(commaIdx + 8);
            }
            byte[] bytes = Base64.decode(cleanBase64, Base64.DEFAULT);

            String baseFileName = new File(fileName).getName();
            String safeName = baseFileName.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
            if (safeName.isEmpty() || safeName.equals(".") || safeName.equals("..")) safeName = "invoice.pdf";

            File cacheDir = getContext().getCacheDir();
            File outFile = new File(cacheDir, safeName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(bytes);
                fos.flush();
            }

            Uri contentUri = FileProvider.getUriForFile(
                getContext(),
                getContext().getPackageName() + ".fileprovider",
                outFile
            );

            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType(mimeType);
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.setClipData(ClipData.newRawUri("", contentUri));
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
            if (text != null && !text.isEmpty()) {
                shareIntent.putExtra(Intent.EXTRA_TEXT, text);
            }
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            Intent chooser = Intent.createChooser(shareIntent, title);
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            if (getActivity() != null) {
                getActivity().startActivity(chooser);
            } else {
                getContext().startActivity(chooser);
            }

            JSObject res = new JSObject();
            res.put("success", true);
            call.resolve(res);
        } catch (Exception e) {
            call.reject("فشل مشاركة الملف: " + e.getMessage());
        }
    }
}

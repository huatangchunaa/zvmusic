package com.xiaoruan.zvmusic;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Color;
import android.widget.RemoteViews;

import java.io.File;
import java.util.ArrayList;

public class ZvWidget extends AppWidgetProvider {
    protected String singer = "";
    protected String colorHex = "#66ccff";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget);
            String brand = singer.isEmpty() ? "中V音乐 · VOCALOID CHINA" : (singer + " · 中V音乐");
            String title = "点一下，进来看歌";
            String sub = "";
            try {
                File f = new File(context.getFilesDir(), "zv_index.db");
                if (f.exists()) {
                    SQLiteDatabase db = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
                    String sql = singer.isEmpty()
                            ? "SELECT title, up_name, singers FROM videos WHERE status=0 ORDER BY play DESC LIMIT 30"
                            : "SELECT title, up_name, singers FROM videos WHERE status=0 AND singers LIKE '%" + singer + "%' ORDER BY play DESC LIMIT 30";
                    Cursor c = db.rawQuery(sql, null);
                    ArrayList<String[]> rows = new ArrayList<String[]>();
                    while (c.moveToNext()) rows.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
                    c.close();
                    db.close();
                    if (!rows.isEmpty()) {
                        String[] r = rows.get((int)(Math.random() * rows.size()));
                        title = r[0];
                        sub = r[1] + ((r[2] != null && r[2].length() > 0) ? " · " + r[2].split(",")[0] : "");
                    }
                }
            } catch (Exception e) {
            }
            rv.setTextViewText(R.id.w_brand, brand);
            rv.setTextViewText(R.id.w_title, title);
            rv.setTextViewText(R.id.w_sub, sub);
            try { rv.setTextColor(R.id.w_brand, Color.parseColor(colorHex)); } catch (Exception e) {}
            Intent it = new Intent(context, MainActivity.class);
            it.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT);
            rv.setOnClickPendingIntent(R.id.w_box, pi);
            appWidgetManager.updateAppWidget(id, rv);
        }
    }
}

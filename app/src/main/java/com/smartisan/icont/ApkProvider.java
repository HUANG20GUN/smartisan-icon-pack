package com.smartisan.icont;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 极小的文件出口：把下载好的安装包用 content:// 交给系统安装器。
 * 不引入任何依赖，只实现 openFile / getType，其余按 ContentProvider 契约留空。
 */
public class ApkProvider extends ContentProvider {

    static final String AUTHORITY = "com.smartisan.icont.apk";

    /** 安装包落盘目录：优先外部私有目录（不进媒体库、不需要存储权限），取不到再用内部 */
    static File dir(Context c) {
        File d = c.getExternalFilesDir("apk");
        if (d == null) d = new File(c.getFilesDir(), "apk");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static Uri uriOf(String name) {
        return Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(name));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        String name = uri.getLastPathSegment();
        if (name == null) throw new FileNotFoundException("empty");
        File f = new File(dir(getContext()), name);
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}

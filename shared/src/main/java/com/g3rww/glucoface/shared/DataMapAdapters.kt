package com.g3rww.glucoface.shared

import com.google.android.gms.wearable.DataMap

fun DataMap.asWriter() = object : KeyValueWriter {
    override fun putDouble(key: String, value: Double) = this@asWriter.putDouble(key, value)
    override fun putLong(key: String, value: Long) = this@asWriter.putLong(key, value)
    override fun putString(key: String, value: String) = this@asWriter.putString(key, value)
    override fun putBoolean(key: String, value: Boolean) = this@asWriter.putBoolean(key, value)
}

fun DataMap.asReader() = object : KeyValueReader {
    override fun getDouble(key: String, default: Double) = this@asReader.getDouble(key, default)
    override fun getLong(key: String, default: Long) = this@asReader.getLong(key, default)
    override fun getString(key: String, default: String) = this@asReader.getString(key, default) ?: default
    override fun getBoolean(key: String, default: Boolean) = this@asReader.getBoolean(key, default)
}

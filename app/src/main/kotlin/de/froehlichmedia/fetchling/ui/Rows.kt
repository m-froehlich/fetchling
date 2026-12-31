// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import de.froehlichmedia.fetchling.R

/** The rows of the lists: an icon, two lines and possibly a button. */
object Rows
{
    /**
     * Adds a row to a list.
     *
     * @param list the list
     * @param icon the icon at the start
     * @param title the first line
     * @param subtitle the second line
     *
     * @return the row, for [action] and later changes
     */
    fun add(list: ViewGroup, icon: Drawable?, title: String, subtitle: String): View
    {
        val row = LayoutInflater.from(list.context).inflate(R.layout.row, list, false)
        row.findViewById<ImageView>(R.id.row_icon).setImageDrawable(icon)
        row.findViewById<TextView>(R.id.row_title).text = title
        row.findViewById<TextView>(R.id.row_subtitle).text = subtitle
        list.addView(row)
        return row
    }
    
    /** Shows the button of a [row] made by [add]. */
    fun action(row: View, text: Int, onAction: () -> Unit)
    {
        val title = row.findViewById<TextView>(R.id.row_title).text
        row.findViewById<Button>(R.id.row_action).apply {
            setText(text)
            contentDescription = "${context.getString(text)}: $title"
            visibility = View.VISIBLE
            setOnClickListener { onAction() }
        }
    }
    
    /** Makes the whole [row] react to a tap. */
    fun clickable(row: View, onClick: () -> Unit)
    {
        val effect = TypedValue()
        row.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, effect, true)
        row.setBackgroundResource(effect.resourceId)
        row.setOnClickListener { onClick() }
    }
    
    /** @return the icon of an app, or a neutral one if the app is gone or hidden */
    fun icon(context: Context, packageName: String): Drawable = try
    {
        context.packageManager.getApplicationIcon(packageName)
    }
    catch (_: PackageManager.NameNotFoundException)
    {
        context.packageManager.defaultActivityIcon
    }
}

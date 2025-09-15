package dev.break1nbad.requiem.notification

import com.intellij.notification.Notification
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.util.Consumer

/**
 * Enhanced notification system using the latest PyCharm 2024.3.5 API
 * with improved visual presentation and interactive features.
 */
object Notifier {
    private const val GROUP_ID = "RequiRem"
    private const val PLUGIN_DISPLAY_NAME = "RequiRem"

    /**
     * Core notification method with support for actions and improved presentation.
     *
     * @param project The current project or null for application-level notifications
     * @param title The notification title
     * @param content The notification content/body
     * @param type The notification type (error, warning, info)
     * @param actions Optional list of actions to be attached to the notification
     * @return The created notification object
     */
    private fun notify(
        project: Project?, 
        title: String,
        content: String, 
        type: NotificationType,
        vararg actions: NotificationAction
    ): Notification {
        val notification = NotificationGroupManager.getInstance()
            .getNotificationGroup(GROUP_ID)
            .createNotification(title, content, type)
            
        // Add any actions if provided
        actions.forEach { notification.addAction(it) }
        
        // Display the notification
        notification.notify(project)
        return notification
    }

    /**
     * Shows an error notification.
     *
     * @param project The current project or null
     * @param title The notification title
     * @param content The error details
     * @return The created notification
     */
    fun notifyError(project: Project?, title: String, content: String): Notification {
        return notify(project, title, content, NotificationType.ERROR)
    }

    /**
     * Shows an informational notification.
     *
     * @param project The current project or null
     * @param title The notification title
     * @param content The information details
     * @return The created notification
     */
    fun notifyInformation(project: Project?, title: String, content: String): Notification {
        return notify(project, title, content, NotificationType.INFORMATION)
    }
    
    /**
     * Shows a warning notification.
     *
     * @param project The current project or null
     * @param title The notification title
     * @param content The warning details
     * @return The created notification
     */
    fun notifyWarning(project: Project?, title: String, content: String): Notification {
        return notify(project, title, content, NotificationType.WARNING)
    }
    
    /**
     * Shows an installation success notification with the option to view in the Python Packages tool window.
     *
     * @param project The current project
     * @param packageName Name of the installed package
     * @param details Additional installation details
     * @return The created notification
     */
    fun notifyPackageInstalled(project: Project?, packageName: String, details: String = "Successfully installed"): Notification {
        // Create an action to open the Python Packages tool window
        val viewPackagesAction = object : NotificationAction("View Python Packages") {
            override fun actionPerformed(e: AnActionEvent, notification: Notification) {
                project?.let {
                    // Try to open the Python Packages tool window if available
                    try {
                        ToolWindowManager.getInstance(it).getToolWindow("Python Packages")?.show(null)
                    } catch (ex: Exception) {
                        // Ignore if tool window isn't available
                    }
                }
                notification.expire()
            }
        }
        
        return notify(
            project, 
            packageName, 
            details, 
            NotificationType.INFORMATION,
            viewPackagesAction
        )
    }
    
    /**
     * Shows an installation failure notification with additional details.
     *
     * @param project The current project
     * @param packageName Name of the package that failed to install
     * @param errorDetails Error details or exception message
     * @param retryAction Optional retry action handler
     * @return The created notification
     */
    fun notifyPackageInstallationFailed(
        project: Project?, 
        packageName: String, 
        errorDetails: String, 
        retryAction: Consumer<AnActionEvent>? = null
    ): Notification {
        val actions = mutableListOf<NotificationAction>()
        
        // Add retry action if provided
        if (retryAction != null) {
            val retry = object : NotificationAction("Retry Installation") {
                override fun actionPerformed(e: AnActionEvent, notification: Notification) {
                    retryAction.consume(e)
                    notification.expire()
                }
            }
            actions.add(retry)
        }
        
        return notify(
            project, 
            "Failed to install $packageName", 
            errorDetails, 
            NotificationType.ERROR,
            *actions.toTypedArray()
        )
    }
}

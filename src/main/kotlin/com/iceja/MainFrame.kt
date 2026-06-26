package com.iceja

import org.json.JSONArray
import org.json.JSONObject
import java.awt.BorderLayout
import java.awt.Font
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.*
import javax.swing.text.DefaultCaret

class MainFrame : JFrame("Iceja Code") {

    private val outputArea = JTextArea().apply {
        isEditable = false
        font = Font("Monospaced", Font.PLAIN, 13)
        lineWrap = true
        wrapStyleWord = true
    }

    private val inputField = JTextField()
    private val sendButton = JButton("Send")

    private val history = JSONArray()
    private var running = false

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        setSize(900, 600)
        setLocationRelativeTo(null)

        val scrollPane = JScrollPane(outputArea)
        (outputArea.caret as DefaultCaret).updatePolicy = DefaultCaret.ALWAYS_UPDATE

        val bottomPanel = JPanel(BorderLayout())
        bottomPanel.border = BorderFactory.createEmptyBorder(4, 4, 4, 4)
        bottomPanel.add(inputField, BorderLayout.CENTER)
        bottomPanel.add(sendButton, BorderLayout.EAST)

        add(scrollPane, BorderLayout.CENTER)
        add(bottomPanel, BorderLayout.SOUTH)

        val sendAction = {
            if (!running) {
                val text = inputField.text.trim()
                if (text.isNotEmpty()) {
                    inputField.text = ""
                    appendOutput("You: $text\n")
                    history.put(JSONObject().apply {
                        put("role", "user")
                        put("content", text)
                    })
                    running = true
                    sendButton.isEnabled = false
                    inputField.isEnabled = false
                    Thread {
                        try {
                            agentLoop(history) { appendOutput(it) }
                        } catch (e: Exception) {
                            appendOutput("Error: ${e.message}\n")
                            e.printStackTrace()
                        } finally {
                            SwingUtilities.invokeLater {
                                running = false
                                sendButton.isEnabled = true
                                inputField.isEnabled = true
                                inputField.requestFocus()
                            }
                        }
                    }.apply { isDaemon = true }.start()
                }
            }
        }

        sendButton.addActionListener { sendAction() }
        inputField.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ENTER) sendAction()
            }
        })
    }

    private fun appendOutput(text: String) {
        SwingUtilities.invokeLater {
            outputArea.append(text)
        }
    }
}

fun main() {
    if (API_KEY.isEmpty()) {
        JOptionPane.showMessageDialog(null,
            "API key not found in ../secret.key",
            "Error", JOptionPane.ERROR_MESSAGE)
        return
    }
    SwingUtilities.invokeLater {
        MainFrame().isVisible = true
    }
}

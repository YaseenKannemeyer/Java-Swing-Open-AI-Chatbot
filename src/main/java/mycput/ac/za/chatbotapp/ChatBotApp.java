package mycput.ac.za.chatbotapp;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.sql.*;
import java.util.*;
import java.io.IOException;

import okhttp3.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * ChatBotApp is a Java Swing application that acts as a chatbot.
 * It can provide lecturer information from a local Derby database
 * and answer general questions using OpenAI GPT.
 */
public class ChatBotApp extends JFrame {

    // Swing components
    private JTextArea chatArea;   // Area to display chat messages
    private JTextField inputField; // Field where user types messages
    private JButton sendButton;    // Button to send messages
    private java.sql.Connection conn; // Database connection

    // OpenAI GPT settings
    private static final String OPENAI_API_KEY = "YOUR_OPENAI_API_KEY_HERE"; // Replace with your key
    private static final String OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions";

    /**
     * Constructor sets up the GUI and initializes database.
     */
    public ChatBotApp() {
        setTitle("AI-Style ChatBot - Lecturer Info");
        setSize(600, 400);
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        // Initialize chat area
        chatArea = new JTextArea();
        chatArea.setEditable(false);
        chatArea.setLineWrap(true); // Wrap long lines
        JScrollPane scrollPane = new JScrollPane(chatArea);

        // Initialize input field and send button
        inputField = new JTextField();
        sendButton = new JButton("Send");

        // Input panel containing field + button
        JPanel inputPanel = new JPanel(new BorderLayout());
        inputPanel.add(inputField, BorderLayout.CENTER);
        inputPanel.add(sendButton, BorderLayout.EAST);

        // Add components to JFrame
        add(scrollPane, BorderLayout.CENTER);
        add(inputPanel, BorderLayout.SOUTH);

        // Event listeners for sending messages
        sendButton.addActionListener(this::processMessage);
        inputField.addActionListener(this::processMessage);

        // Connect to Derby database and ensure Lecturer table exists
        connectDatabase();
        ensureLecturerTable();

        // Initial message
        chatArea.append("ChatBot: Hello! Ask me anything about lecturers or general questions.\n");
    }

    // =================== DATABASE METHODS ===================

    /**
     * Connects to Apache Derby database.
     */
    private void connectDatabase() {
        try {
            String url = "jdbc:derby://localhost:1527/TestDB;create=true";
            String user = "TestDB";
            String pass = "TestDB";
            conn = DriverManager.getConnection(url, user, pass);
            System.out.println("Connected to Derby DB");
        } catch (SQLException e) {
            e.printStackTrace();
            JOptionPane.showMessageDialog(this, "Database connection failed!");
        }
    }

    /**
     * Ensures the Lecturer table exists, and inserts some sample data.
     */
    private void ensureLecturerTable() {
        try (Statement stmt = conn.createStatement()) {
            // Create table if it doesn't exist
            stmt.executeUpdate(
                "CREATE TABLE Lecturer (" +
                "ID INT PRIMARY KEY GENERATED ALWAYS AS IDENTITY, " +
                "FirstName VARCHAR(50), " +
                "LastName VARCHAR(50), " +
                "Email VARCHAR(100), " +
                "PhoneNumber VARCHAR(20))"
            );

            // Insert sample lecturers
            stmt.executeUpdate("INSERT INTO Lecturer (FirstName, LastName, Email, PhoneNumber) VALUES " +
                    "('Zandile','GQADA','zandile.gqada@cput.ac.za','021-1234567')," +
                    "('Ayodeji','AFOLAYAN','ayodeji.afolayan@cput.ac.za','021-2345678')," +
                    "('Nicole','WESSELS','nicole.wessels@cput.ac.za','021-3456789')");
        } catch (SQLException e) {
            if (!"X0Y32".equals(e.getSQLState())) e.printStackTrace(); // Ignore "table already exists" error
        }
    }

    /**
     * Queries the Lecturer table for information based on user input.
     * @param input The user's message.
     * @return A response about the lecturer or a "not found" message.
     */
    private String getLecturerResponse(String input) throws SQLException {
        String sql = "SELECT FirstName, LastName, Email, PhoneNumber FROM Lecturer";
        try (Statement stmt = conn.createStatement(); ResultSet rs = stmt.executeQuery(sql)) {
            input = input.toLowerCase();
            while (rs.next()) {
                String firstName = rs.getString("FirstName");
                String lastName = rs.getString("LastName");
                String fullName = firstName + " " + lastName;
                String email = rs.getString("Email");
                String phone = rs.getString("PhoneNumber");

                // Check if user input matches any lecturer
                if (input.contains(fullName.toLowerCase()) ||
                    input.contains(firstName.toLowerCase()) ||
                    input.contains(lastName.toLowerCase())) {

                    if (input.contains("email")) {
                        return fullName + "'s email is: " + email;
                    } else if (input.contains("phone") || input.contains("number")) {
                        return fullName + "'s phone number is: " + phone;
                    } else {
                        return fullName + " can be reached at " + email + " or " + phone;
                    }
                }
            }
        }
        return "I couldn't find that lecturer.";
    }

    // =================== INTERNET CHECK ===================

    /**
     * Checks if internet is available by connecting to Google.
     * @return true if internet is reachable, false otherwise
     */
    private boolean isInternetAvailable() {
        try {
            URL url = new URL("https://www.google.com");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(3000); // 3 seconds timeout
            connection.connect();
            return connection.getResponseCode() == 200;
        } catch (Exception e) {
            System.out.println("Internet check failed: " + e.getMessage());
            return false;
        }
    }

    // =================== CHAT PROCESSING ===================

    /**
     * Processes user input from GUI.
     */
    private void processMessage(ActionEvent e) {
        String userInput = inputField.getText().trim();
        if (userInput.isEmpty()) return;

        chatArea.append("You: " + userInput + "\n");
        inputField.setText("");

        String response;

        try {
            // Try to find lecturer info first
            response = getLecturerResponse(userInput);

            // If lecturer not found, call GPT
            if (response.equals("I couldn't find that lecturer.")) {
                if (!isInternetAvailable()) {
                    response = "Cannot reach AI service. Check your internet connection.";
                    System.out.println("DEBUG: Internet not available");
                } else {
                    try {
                        System.out.println("DEBUG: Sending request to GPT with message: " + userInput);
                        response = askGPT(userInput);
                        System.out.println("DEBUG: GPT response received: " + response);
                    } catch (IOException ex) {
                        ex.printStackTrace();
                        response = "AI error: " + ex.getMessage();
                    }
                }
            }

        } catch (SQLException ex) {
            ex.printStackTrace();
            response = "Error talking to database.";
        }

        chatArea.append("ChatBot: " + response + "\n");
    }

    // =================== GPT REQUEST ===================

    /**
     * Calls OpenAI GPT API to get a response to user input.
     * @param userMessage The message from the user
     * @return GPT response
     * @throws IOException If there is a network or API error
     */
    private String askGPT(String userMessage) throws IOException {
        OkHttpClient client = new OkHttpClient.Builder()
                .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .writeTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .build();

        // Prepare JSON payload for GPT
        Map<String, Object> payload = new HashMap<>();
        payload.put("model", "gpt-3.5-turbo");

        ArrayList<Map<String, String>> messages = new ArrayList<>();
        messages.add(Map.of("role", "system", "content", "You are a helpful assistant."));
        messages.add(Map.of("role", "user", "content", userMessage));
        payload.put("messages", messages);

        ObjectMapper mapper = new ObjectMapper();
        String json = mapper.writeValueAsString(payload);

        RequestBody body = RequestBody.create(json, MediaType.parse("application/json"));

        Request request = new Request.Builder()
                .url(OPENAI_ENDPOINT)
                .header("Authorization", "Bearer " + OPENAI_API_KEY)
                .post(body)
                .build();

        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("AI request failed with code=" + response.code());
            }

            Map<?, ?> map = mapper.readValue(response.body().string(), Map.class);
            ArrayList<?> choices = (ArrayList<?>) map.get("choices");
            if (choices != null && !choices.isEmpty()) {
                Map<?, ?> firstChoice = (Map<?, ?>) choices.get(0);
                Map<?, ?> message = (Map<?, ?>) firstChoice.get("message");
                if (message != null) {
                    return ((String) message.get("content")).trim();
                }
            }
        } catch (IOException e) {
            throw new IOException("Error connecting to AI: " + e.getMessage(), e);
        }

        return "No response from AI.";
    }

    // =================== MAIN ===================

    /**
     * Main method launches the GUI.
     */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            ChatBotApp app = new ChatBotApp();
            app.setVisible(true);
        });
    }
}

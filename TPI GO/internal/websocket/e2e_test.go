package websocket

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strconv"
	"strings"
	"testing"
	"time"

	"github.com/dominguez-j/chat/internal/channel"
	"github.com/dominguez-j/chat/internal/message"
	"github.com/gin-gonic/gin"
	"github.com/gorilla/websocket"
	"github.com/stretchr/testify/assert"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

type testEnv struct {
	server *httptest.Server
	db     *gorm.DB
	api    *http.Client
}

type wsTestClient struct {
	conn     *websocket.Conn
	received chan []byte
}

func setupE2E() *testEnv {
	db, _ := gorm.Open(sqlite.Open("file::memory:?cache=shared"), &gorm.Config{})
	_ = db.AutoMigrate(&channel.Channel{}, &message.Message{})

	db.Exec("DELETE FROM messages")
	db.Exec("DELETE FROM channels")

	gin.SetMode(gin.TestMode)
	router := gin.Default()

	channelRepo := channel.NewRepository(db)
	channelSvc := channel.NewService(channelRepo)
	channel.NewHandler(channelSvc).RegisterRoutes(router.Group(""))

	messageRepo := message.NewRepository(db)
	messageSvc := message.NewService(messageRepo)
	message.NewHandler(messageSvc).RegisterRoutes(router.Group(""))

	NewHandler(channelRepo, messageSvc).RegisterRoutes(router.Group(""))

	server := httptest.NewServer(router)
	return &testEnv{server: server, db: db, api: server.Client()}
}

func (env *testEnv) createChannel(name string) uint {
	body := `{"name":"` + name + `"}`
	res, _ := env.api.Post(env.server.URL+"/channels", "application/json", strings.NewReader(body))
	var response struct {
		Data channel.ChannelResponse `json:"data"`
	}
	_ = json.NewDecoder(res.Body).Decode(&response)
	return response.Data.ID
}

func (env *testEnv) connectWS(channelID uint) (*wsTestClient, error) {
	wsURL := strings.Replace(env.server.URL, "http", "ws", 1) + "/channels/" + intToStr(channelID) + "/ws"
	conn, _, err := websocket.DefaultDialer.Dial(wsURL, nil)
	if err != nil {
		return nil, err
	}

	client := &wsTestClient{
		conn:     conn,
		received: make(chan []byte, 10),
	}

	go func() {
		defer conn.Close()
		for {
			_, msg, err := conn.ReadMessage()
			if err != nil {
				close(client.received)
				break
			}
			client.received <- msg
		}
	}()

	return client, nil
}

func intToStr(i uint) string {
	return strconv.FormatUint(uint64(i), 10)
}

func (c *wsTestClient) poll() ([]byte, bool) {
	select {
	case msg := <-c.received:
		return msg, true
	case <-time.After(2 * time.Second):
		return nil, false
	}
}

func TestE2E_FullChatFlow(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()

	chID := env.createChannel("e2e-channel")

	client, err := env.connectWS(chID)
	assert.NoError(t, err)
	defer client.conn.Close()

	event := `{"authorId": 10, "content": "Mensaje inicial E2E"}`
	_ = client.conn.WriteMessage(websocket.TextMessage, []byte(event))

	msgBytes, ok := client.poll()
	assert.True(t, ok)

	var msgResp message.MessageResponse
	_ = json.Unmarshal(msgBytes, &msgResp)
	assert.NotZero(t, msgResp.ID)
	assert.Equal(t, uint(10), msgResp.AuthorID)
	assert.Equal(t, "Mensaje inicial E2E", msgResp.Content)
	assert.Nil(t, msgResp.EditedAt)

	editEvent := map[string]any{"id": msgResp.ID, "authorId": 10, "content": "Mensaje corregido E2E"}
	editBytes, _ := json.Marshal(editEvent)
	_ = client.conn.WriteMessage(websocket.TextMessage, editBytes)

	editedBytes, ok := client.poll()
	assert.True(t, ok)

	var editedResp message.MessageResponse
	_ = json.Unmarshal(editedBytes, &editedResp)
	assert.Equal(t, msgResp.ID, editedResp.ID)
	assert.Equal(t, "Mensaje corregido E2E", editedResp.Content)
	assert.NotNil(t, editedResp.EditedAt)
}

func TestE2E_BroadcastReachesAllClients(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()
	chID := env.createChannel("e2e-broadcast")

	sender, _ := env.connectWS(chID)
	listener, _ := env.connectWS(chID)

	time.Sleep(100 * time.Millisecond)

	event := `{"authorId": 1, "content": "para todos"}`
	_ = sender.conn.WriteMessage(websocket.TextMessage, []byte(event))

	msgSender, ok1 := sender.poll()
	msgListener, ok2 := listener.poll()

	assert.True(t, ok1)
	assert.True(t, ok2)
	assert.Equal(t, msgSender, msgListener)
}

func TestE2E_MessagesAreIsolatedBetweenChannels(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()

	chA := env.createChannel("isolation-a")
	chB := env.createChannel("isolation-b")

	clientA, _ := env.connectWS(chA)
	clientB, _ := env.connectWS(chB)

	_ = clientA.conn.WriteMessage(websocket.TextMessage, []byte(`{"authorId": 1, "content": "solo para A"}`))

	msgA, okA := clientA.poll()
	assert.True(t, okA)
	assert.Contains(t, string(msgA), "solo para A")

	_, okB := clientB.poll()
	assert.False(t, okB)
}

func TestE2E_EditWithWrongAuthor_ReturnsError(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()
	chID := env.createChannel("wrong-author")

	author, _ := env.connectWS(chID)
	impostor, _ := env.connectWS(chID)

	_ = author.conn.WriteMessage(websocket.TextMessage, []byte(`{"authorId": 5, "content": "original"}`))
	msgBytes, _ := author.poll()
	impostor.poll()

	var msgResp message.MessageResponse
	_ = json.Unmarshal(msgBytes, &msgResp)

	editEvent := map[string]any{"id": msgResp.ID, "authorId": 999, "content": "intento ajeno"}
	editBytes, _ := json.Marshal(editEvent)
	_ = impostor.conn.WriteMessage(websocket.TextMessage, editBytes)

	errorBytes, ok := impostor.poll()
	assert.True(t, ok)
	assert.Contains(t, string(errorBytes), "error")

	_, okAuthor := author.poll()
	assert.False(t, okAuthor)
}

func TestE2E_RestHistoryReflectsWSActivity(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()
	chID := env.createChannel("history")

	client, _ := env.connectWS(chID)
	_ = client.conn.WriteMessage(websocket.TextMessage, []byte(`{"authorId": 1, "content": "ws msg"}`))
	client.poll()

	res, _ := env.api.Get(env.server.URL + "/channels/" + intToStr(chID) + "/messages")
	assert.Equal(t, http.StatusOK, res.StatusCode)

	var historyResp struct {
		Data []message.MessageResponse `json:"data"`
	}
	_ = json.NewDecoder(res.Body).Decode(&historyResp)

	assert.Len(t, historyResp.Data, 1)
	assert.Equal(t, "ws msg", historyResp.Data[0].Content)
}

func TestE2E_ConnectNonExistentChannel_ReturnsError(t *testing.T) {
	env := setupE2E()
	defer env.server.Close()

	_, err := env.connectWS(999999)
	assert.Error(t, err)
}

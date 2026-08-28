package websocket

import (
	"encoding/json"
	"log"
	"net/http"
	"strconv"
	"sync"

	"github.com/dominguez-j/chat/internal/channel"
	"github.com/dominguez-j/chat/internal/message"
	"github.com/gin-gonic/gin"
	"github.com/gorilla/websocket"
)

var upgrader = websocket.Upgrader{
	CheckOrigin: func(r *http.Request) bool {
		return true
	},
}

type WsErrorFrame struct {
	Error string `json:"error"`
}

type Handler struct {
	channelRepo channel.Repository
	messageSvc  message.Service
	sessions    map[uint]map[*websocket.Conn]bool
	mu          sync.RWMutex
}

func NewHandler(channelRepo channel.Repository, messageSvc message.Service) *Handler {
	return &Handler{
		channelRepo: channelRepo,
		messageSvc:  messageSvc,
		sessions:    make(map[uint]map[*websocket.Conn]bool),
	}
}

func (h *Handler) RegisterRoutes(router *gin.RouterGroup) {
	router.GET("/channels/:channelId/ws", h.HandleWebSocket)
}

func (h *Handler) HandleWebSocket(c *gin.Context) {
	channelID, err := strconv.ParseUint(c.Param("channelId"), 10, 32)
	if err != nil {
		c.JSON(http.StatusBadRequest, gin.H{"error": "invalid channel ID"})
		return
	}
	chID := uint(channelID)

	history, err := h.messageSvc.GetMessagesByChannelId(chID)
	if err != nil {
		c.JSON(http.StatusNotFound, gin.H{"error": "channel does not exist"})
		return
	}

	conn, err := upgrader.Upgrade(c.Writer, c.Request, nil)
	if err != nil {
		log.Println("Error upgrading to websocket:", err)
		return
	}
	defer conn.Close()

	h.addSession(chID, conn)
	defer h.removeSession(chID, conn)

	for _, msg := range history {
		_ = conn.WriteJSON(msg)
	}

	for {
		_, p, err := conn.ReadMessage()
		if err != nil {
			break
		}

		var event message.SendOrEditMessageEvent
		if err := json.Unmarshal(p, &event); err != nil {
			_ = conn.WriteJSON(WsErrorFrame{Error: "Invalid message payload"})
			continue
		}

		res, err := h.messageSvc.HandleSendOrEditMessage(chID, event)
		if err != nil {
			_ = conn.WriteJSON(WsErrorFrame{Error: err.Error()})
			continue
		}

		h.broadcast(chID, res)
	}
}

func (h *Handler) addSession(channelID uint, conn *websocket.Conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.sessions[channelID] == nil {
		h.sessions[channelID] = make(map[*websocket.Conn]bool)
	}
	h.sessions[channelID][conn] = true
}

func (h *Handler) removeSession(channelID uint, conn *websocket.Conn) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if _, ok := h.sessions[channelID]; ok {
		delete(h.sessions[channelID], conn)
	}
}

func (h *Handler) broadcast(channelID uint, msg message.MessageResponse) {
	h.mu.RLock()
	defer h.mu.RUnlock()

	sessions := h.sessions[channelID]
	for conn := range sessions {
		err := conn.WriteJSON(msg)
		if err != nil {
			conn.Close()
			delete(h.sessions[channelID], conn)
		}
	}
}

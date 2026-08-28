package message

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"testing"

	"github.com/gin-gonic/gin"
	"github.com/stretchr/testify/assert"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

type Channel struct {
	ID   uint `gorm:"primaryKey"`
	Name string
}

func setupTestDB() (*gorm.DB, Repository) {
	db, _ := gorm.Open(sqlite.Open("file::memory:?cache=shared"), &gorm.Config{})
	_ = db.AutoMigrate(&Channel{}, &Message{})

	db.Exec("DELETE FROM messages")
	db.Exec("DELETE FROM channels")

	return db, NewRepository(db)
}

func setupTestRouter(svc Service) *gin.Engine {
	gin.SetMode(gin.TestMode)
	router := gin.Default()
	handler := NewHandler(svc)
	handler.RegisterRoutes(router.Group(""))
	return router
}

func TestHandleSendOrEditMessage_CreatesNewMessage(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	db.Create(&Channel{ID: 1, Name: "general"})

	event := SendOrEditMessageEvent{AuthorID: 5, Content: "hola a todos!"}
	res, err := svc.HandleSendOrEditMessage(1, event)

	assert.NoError(t, err)
	assert.NotZero(t, res.ID)
	assert.Equal(t, uint(1), res.ChannelID)
	assert.Equal(t, uint(5), res.AuthorID)
	assert.Equal(t, "hola a todos!", res.Content)
	assert.Nil(t, res.EditedAt)
}

func TestHandleSendOrEditMessage_TrimsContent(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	db.Create(&Channel{ID: 1, Name: "general"})

	event := SendOrEditMessageEvent{AuthorID: 5, Content: "  con espacios  "}
	res, _ := svc.HandleSendOrEditMessage(1, event)

	assert.Equal(t, "con espacios", res.Content)
}

func TestHandleSendOrEditMessage_EditsMessage(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	db.Create(&Channel{ID: 1, Name: "general"})

	created, _ := svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{AuthorID: 3, Content: "original"})

	edited, err := svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{ID: &created.ID, AuthorID: 3, Content: "corregido"})

	assert.NoError(t, err)
	assert.Equal(t, created.ID, edited.ID)
	assert.Equal(t, "corregido", edited.Content)
	assert.NotNil(t, edited.EditedAt)
}

func TestHandleSendOrEditMessage_DifferentAuthor_ThrowsException(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	db.Create(&Channel{ID: 1, Name: "general"})

	created, _ := svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{AuthorID: 3, Content: "original"})

	_, err := svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{ID: &created.ID, AuthorID: 999, Content: "intento hacker"})

	assert.ErrorIs(t, err, ErrNotOriginalAuthor)
}

func TestGetMessagesByChannelId_ReturnsOrderedHistory(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	db.Create(&Channel{ID: 1, Name: "general"})

	_, _ = svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{AuthorID: 1, Content: "primero"})
	_, _ = svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{AuthorID: 2, Content: "segundo"})

	messages, err := svc.GetMessagesByChannelId(1)

	assert.NoError(t, err)
	assert.Len(t, messages, 2)
	assert.Equal(t, "primero", messages[0].Content)
	assert.Equal(t, "segundo", messages[1].Content)
}

func TestController_GetMessages_ReturnsOrderedHistory(t *testing.T) {
	db, repo := setupTestDB()
	svc := NewService(repo)
	router := setupTestRouter(svc)
	db.Create(&Channel{ID: 1, Name: "general"})
	_, _ = svc.HandleSendOrEditMessage(1, SendOrEditMessageEvent{AuthorID: 1, Content: "hola!"})

	w := httptest.NewRecorder()
	req, _ := http.NewRequest(http.MethodGet, "/channels/1/messages", nil)
	router.ServeHTTP(w, req)

	assert.Equal(t, http.StatusOK, w.Code)

	var response struct {
		Data []MessageResponse `json:"data"`
	}
	_ = json.Unmarshal(w.Body.Bytes(), &response)
	assert.Len(t, response.Data, 1)
	assert.Equal(t, "hola!", response.Data[0].Content)
}

func TestController_GetMessages_ChannelNotFound_Returns404(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)
	router := setupTestRouter(svc)

	w := httptest.NewRecorder()
	req, _ := http.NewRequest(http.MethodGet, "/channels/999/messages", nil)
	router.ServeHTTP(w, req)

	assert.Equal(t, http.StatusNotFound, w.Code)
}

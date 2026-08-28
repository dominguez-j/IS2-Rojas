package channel

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"github.com/gin-gonic/gin"
	"github.com/stretchr/testify/assert"
	"gorm.io/driver/sqlite"
	"gorm.io/gorm"
)

func setupTestDB() (*gorm.DB, Repository) {
	db, _ := gorm.Open(sqlite.Open("file::memory:?cache=shared"), &gorm.Config{})
	_ = db.AutoMigrate(&Channel{})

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

func TestCreateChannel_Success(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)

	req := CreateChannelRequest{Name: "general"}
	res, err := svc.CreateChannel(req)

	assert.NoError(t, err)
	assert.NotZero(t, res.ID)
	assert.Equal(t, "general", res.Name)
	assert.NotZero(t, res.CreatedAt)

	exists, _ := repo.ExistsByName("general")
	assert.True(t, exists)
}

func TestCreateChannel_DuplicateName_ThrowsException(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)

	_, _ = svc.CreateChannel(CreateChannelRequest{Name: "random"})
	_, err := svc.CreateChannel(CreateChannelRequest{Name: "random"})

	assert.ErrorIs(t, err, ErrDuplicateChannel)
}

func TestGetAllChannels_ReturnsOrderedList(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)

	_, _ = svc.CreateChannel(CreateChannelRequest{Name: "canal-a"})
	_, _ = svc.CreateChannel(CreateChannelRequest{Name: "canal-b"})

	channels, err := svc.GetAllChannels()
	assert.NoError(t, err)
	assert.Len(t, channels, 2)
	assert.Equal(t, "canal-a", channels[0].Name)
	assert.Equal(t, "canal-b", channels[1].Name)
}

func TestController_CreateChannel_Success(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)
	router := setupTestRouter(svc)

	body := `{"name": "general"}`
	w := httptest.NewRecorder()
	req, _ := http.NewRequest(http.MethodPost, "/channels", strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")

	router.ServeHTTP(w, req)

	assert.Equal(t, http.StatusCreated, w.Code)

	var response struct {
		Data ChannelResponse `json:"data"`
	}
	_ = json.Unmarshal(w.Body.Bytes(), &response)
	assert.Equal(t, "general", response.Data.Name)
}

func TestController_CreateChannel_Duplicate_Returns409(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)
	router := setupTestRouter(svc)

	_, _ = svc.CreateChannel(CreateChannelRequest{Name: "general"})

	body := `{"name": "general"}`
	w := httptest.NewRecorder()
	req, _ := http.NewRequest(http.MethodPost, "/channels", strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")

	router.ServeHTTP(w, req)

	assert.Equal(t, http.StatusConflict, w.Code)
}

func TestController_CreateChannel_EmptyName_Returns400(t *testing.T) {
	_, repo := setupTestDB()
	svc := NewService(repo)
	router := setupTestRouter(svc)

	body := `{"name": ""}`
	w := httptest.NewRecorder()
	req, _ := http.NewRequest(http.MethodPost, "/channels", strings.NewReader(body))
	req.Header.Set("Content-Type", "application/json")

	router.ServeHTTP(w, req)

	assert.Equal(t, http.StatusBadRequest, w.Code)
}

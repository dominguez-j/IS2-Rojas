package errors

import (
	"github.com/gin-gonic/gin"
)

type ErrorResponse struct {
	Type     string `json:"type"`
	Title    string `json:"title"`
	Status   int    `json:"status"`
	Detail   string `json:"detail"`
	Instance string `json:"instance"`
}

func SendError(c *gin.Context, status int, title, detail string) {
	errResp := ErrorResponse{
		Type:     "about:blank",
		Title:    title,
		Status:   status,
		Detail:   detail,
		Instance: c.Request.URL.Path,
	}
	c.Header("Content-Type", "application/problem+json")
	c.JSON(status, errResp)
}
